"""Pruebas del backend de EntrePatitas contra el proyecto de Supabase.

Cubre los criterios del Informe 2:
  * Puntaje de coincidencia (Tabla 1): valores esperados de cada criterio.
  * Seguridad (RLS): reportes ajenos, chats ajenos, ubicación exacta, fotos y funciones internas.
  * Concurrencia e idempotencia (Tabla 22): publicaciones simultáneas, doble confirmación,
    confirmación mientras se oculta un reporte, reintentos del webhook.
  * Notificaciones: secreto del webhook y limpieza de tokens FCM inválidos.
  * Rendimiento (OE6): 50 búsquedas por radio sobre 500 reportes simulados; al menos el 90 %
    debe responder en 3 s o menos, y como máximo el 5 % de las operaciones puede fallar.

Uso:  python pruebas_backend.py            (crea datos de prueba y los borra al terminar)
      python pruebas_backend.py --conservar (no borra los datos de prueba)

Los resultados se guardan en resultados/ (JSON) y se resumen en la salida estándar.
"""

from __future__ import annotations

import argparse
import json
import math
import random
import statistics
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone
from pathlib import Path

import requests

import comun
from comun import CENTRO, DOMINIO_PRUEBA, ErrorApi, Usuario, crear_usuario, sql

AQUI = Path(__file__).parent
FOTO = (AQUI / "fotos" / "hallazgo.jpg").read_bytes()

resultados: list[dict] = []
operaciones = {"total": 0, "errores": 0}
_candado = threading.Lock()


# --- Registro ---------------------------------------------------------------------------

def registrar(grupo: str, nombre: str, ok: bool, detalle: str = ""):
    resultados.append({"grupo": grupo, "prueba": nombre, "ok": bool(ok), "detalle": detalle})
    print(f"  [{'OK ' if ok else 'FALLA'}] {nombre}" + (f" — {detalle}" if detalle else ""))


def contar(ok: bool):
    with _candado:
        operaciones["total"] += 1
        if not ok:
            operaciones["errores"] += 1


def rechazado(fn) -> tuple[bool, str]:
    """True si la operación fue rechazada (error HTTP o ninguna fila afectada)."""
    try:
        r = fn()
    except ErrorApi as e:
        return True, f"rechazado ({e.estado})"
    if r in (None, [], {}, "", "null"):
        return True, "sin filas"
    return False, f"permitido: {str(r)[:120]}"


# --- Datos de prueba --------------------------------------------------------------------

def punto(lat0: float, lng0: float, max_m: float) -> tuple[float, float]:
    """Punto aleatorio a no más de max_m metros del centro dado."""
    r = max_m * math.sqrt(random.random())
    t = random.random() * 2 * math.pi
    dlat = (r * math.cos(t)) / 111_320
    dlng = (r * math.sin(t)) / (111_320 * math.cos(math.radians(lat0)))
    return lat0 + dlat, lng0 + dlng


def publicar(u: Usuario, tipo: str, lat: float, lng: float, *, especie=1, color=6, tamano=2,
             sexo="HEMBRA", responsable=True, etiquetas=("cafe",), con_foto=True, horas=1) -> str:
    rid = str(uuid.uuid4())
    fotos = []
    if con_foto:
        ruta = f"{u.id}/{rid}/1.jpg"
        u.subir_foto(ruta, FOTO)
        fotos.append(ruta)
    u.rpc("publicar_reporte", p_id=rid, p_tipo=tipo, p_especie_id=especie, p_color_id=color,
          p_tamano_id=tamano, p_raza_id=None, p_sexo=sexo,
          p_nombre_mascota="Prueba" if tipo == "PERDIDA" else None,
          p_con_responsable=responsable if tipo == "HALLAZGO" else None,
          p_fecha_evento=(datetime.now(timezone.utc) - timedelta(hours=horas)).isoformat(),
          p_lat=lat, p_lng=lng, p_fotos=fotos,
          p_etiquetas=[{"etiqueta": e, "origen": "MLKIT"} for e in etiquetas])
    return rid


def coincidencias_de(rid: str) -> list[dict]:
    return sql("select id, estado, puntaje, notificada_en from public.coincidencia "
               f"where reporte_perdida_id = '{rid}' or reporte_hallazgo_id = '{rid}'")


def coincidencia_par(perdida: str, hallazgo: str, segundos: float = 10) -> dict | None:
    """Coincidencia entre un par concreto (otros reportes de prueba cercanos también pueden coincidir)."""
    filas = comun.esperar(lambda: sql(
        "select id, estado, puntaje, notificada_en from public.coincidencia "
        f"where reporte_perdida_id = '{perdida}' and reporte_hallazgo_id = '{hallazgo}'"), segundos)
    return filas[0] if filas else None


def intento_sin_efecto(u: Usuario, metodo: str, reporte_id: str, cambios: dict | None = None):
    """Modifica o borra un reporte ajeno como lo haría la app (Prefer: return=minimal).

    PostgREST responde 204 aunque RLS no afecte ninguna fila, por eso se compara el reporte
    antes y después: devuelve None si quedó igual (rechazado por RLS) o la fila modificada.
    """
    consulta = (f"select estado, color_id, tamano_id from public.reporte where id = '{reporte_id}'")
    antes = sql(consulta)
    r = requests.request(metodo, f"{comun.URL}/rest/v1/reporte", headers=u.headers | {"Prefer": "return=minimal"},
                         params={"id": f"eq.{reporte_id}"}, json=cambios, timeout=30)
    if r.status_code >= 400:
        raise ErrorApi(r.status_code, r.text)
    despues = sql(consulta)
    return None if despues == antes else (despues or "borrado")


def secreto_webhook() -> str:
    ruta = comun.CREDENCIALES.parent / "webhook.properties"
    for linea in ruta.read_text(encoding="utf-8").splitlines():
        if linea.startswith("webhook_secreto="):
            return linea.split("=", 1)[1].strip()
    raise SystemExit("Falta webhook_secreto en Credenciales/webhook.properties")


def llamar_funcion(cuerpo: dict, secreto: str | None) -> requests.Response:
    h = {"Content-Type": "application/json"}
    if secreto is not None:
        h["x-webhook-secret"] = secreto
    return requests.post(f"{comun.URL}/functions/v1/notificar-coincidencia", headers=h, json=cuerpo, timeout=60)


# --- 1. Puntaje ------------------------------------------------------------------------

def pruebas_puntaje():
    print("\n1. Puntaje de coincidencia (Tabla 1)")
    def puntaje(ca, cb, ta, tb, ea, eb, sa, sb, ra, rb, d) -> float:
        arr = lambda xs: "array[" + ",".join(f"'{x}'" for x in xs) + "]::text[]"  # noqa: E731
        num = lambda x: "null::smallint" if x is None else f"{x}::smallint"  # noqa: E731
        q = (f"select public.calcular_puntaje({num(ca)},{num(cb)},{num(ta)},{num(tb)},{arr(ea)},{arr(eb)},"
             f"'{sa}'::text,'{sb}'::text,{num(ra)},{num(rb)},{d}::double precision) as p")
        return float(sql(q)[0]["p"])

    H, M, D = "HEMBRA", "MACHO", "DESCONOCIDO"
    casos = [
        ("Todo igual, raza no informada, 0 m", (6, 6, 2, 2, ["cafe"], ["cafe"], H, H, None, None, 0), 95.0),
        ("Todo igual, misma raza definida, 0 m", (6, 6, 2, 2, ["cafe"], ["cafe"], H, H, 2, 2, 0), 100.0),
        ("Color distinto (0 de 30)", (6, 2, 2, 2, [], [], H, H, 2, 2, 0), 55.0),
        ("Tamaño contiguo (10 de 20)", (6, 6, 1, 2, [], [], M, M, 2, 2, 0), 75.0),
        ("Tamaño no contiguo (0 de 20)", (6, 6, 1, 3, [], [], M, M, 2, 2, 0), 65.0),
        ("Sexo desconocido (7,5 de 15)", (6, 6, 2, 2, [], [], D, M, 2, 2, 0), 77.5),
        ("Sexo distinto (0 de 15)", (6, 6, 2, 2, [], [], H, M, 2, 2, 0), 70.0),
        ("Raza mestiza (5 de 10)", (6, 6, 2, 2, [], [], H, H, 1, 2, 0), 80.0),
        ("Razas distintas (0 de 10)", (6, 6, 2, 2, [], [], H, H, 2, 3, 0), 75.0),
        ("Etiquetas: Jaccard 1 de 3 (5 de 15)", (6, 6, 2, 2, ["a", "b"], ["b", "c"], H, H, 2, 2, 0), 90.0),
        ("Cercanía a 2.500 m (5 de 10)", (6, 6, 2, 2, [], [], H, H, 2, 2, 2500), 80.0),
        ("Cercanía a 5.000 m o más (0 de 10)", (6, 6, 2, 2, [], [], H, H, 2, 2, 6000), 75.0),
    ]
    for nombre, args, esperado in casos:
        obtenido = puntaje(*args)
        registrar("Puntaje", nombre, abs(obtenido - esperado) < 0.01, f"esperado {esperado}, obtenido {obtenido}")
        contar(True)


# --- 2. Seguridad ----------------------------------------------------------------------

def pruebas_seguridad(a: Usuario, b: Usuario, admin_tmp: Usuario):
    print("\n2. Seguridad (RLS y permisos)")
    lat, lng = punto(*CENTRO, 1500)
    perdida = publicar(a, "PERDIDA", lat, lng)
    hallazgo = publicar(b, "HALLAZGO", *punto(lat, lng, 300))
    c = [coincidencia_par(perdida, hallazgo)]
    conv = a.rpc("confirmar_coincidencia", p_id=c[0]["id"]) if c[0] else None
    contar(bool(conv))
    tercero = crear_usuario("Tercero de prueba", f"tercero@{DOMINIO_PRUEBA}")

    casos = [
        ("Modificar un reporte ajeno (tabla)", lambda: intento_sin_efecto(tercero, "PATCH", perdida, {"color_id": 1})),
        ("Editar un reporte ajeno (RPC)", lambda: tercero.rpc("editar_reporte", p_id=perdida, p_especie_id=1, p_color_id=1,
                                                              p_tamano_id=1, p_raza_id=None, p_sexo="MACHO", p_nombre_mascota="x",
                                                              p_con_responsable=None, p_fecha_evento=datetime.now(timezone.utc).isoformat(),
                                                              p_lat=lat, p_lng=lng)),
        ("Borrar un reporte ajeno", lambda: intento_sin_efecto(tercero, "DELETE", perdida)),
        ("Leer la ubicación exacta de un reporte ajeno", lambda: tercero.rpc("mi_ubicacion_exacta", p_reporte_id=perdida)),
        ("Leer la tabla de reportes con la ubicación exacta", lambda: tercero.get("reporte", select="id,ubicacion", limit=1)),
        ("Leer mensajes de un chat ajeno", lambda: tercero.get("mensaje", conversacion_id=f"eq.{conv}", select="contenido")),
        ("Leer un chat ajeno", lambda: tercero.get("conversacion", id=f"eq.{conv}")),
        ("Escribir en un chat ajeno", lambda: tercero.insertar("mensaje", {"conversacion_id": conv, "emisor_id": tercero.id, "contenido": "hola"})),
        ("Suplantar al emisor de un mensaje", lambda: b.insertar("mensaje", {"conversacion_id": conv, "emisor_id": a.id, "contenido": "suplantado"})),
        ("Confirmar una coincidencia ajena", lambda: tercero.rpc("confirmar_coincidencia", p_id=c[0]["id"])),
        ("Descartar la coincidencia siendo quien encontró (solo decide el dueño)",
         lambda: b.rpc("descartar_coincidencia", p_id=c[0]["id"]) or b.get("coincidencia", id=f"eq.{c[0]['id']}", estado="eq.DESCARTADA")),
        ("Listar denuncias sin ser ADMIN", lambda: tercero.rpc("listar_denuncias")),
        ("Resolver denuncias sin ser ADMIN", lambda: tercero.rpc("resolver_denuncia", p_reporte_id=perdida, p_acepta=True, p_accion="OCULTAR")),
        ("Ejecutar una función interna del match", lambda: tercero.rpc("evaluar_coincidencias", p_reporte_id=perdida)),
        ("Subir una foto en la carpeta de otra persona", lambda: tercero.subir_foto(f"{a.id}/{perdida}/9.jpg", FOTO)),
        ("Registrarse como ADMIN modificando el perfil", lambda: tercero.actualizar("perfil", {"id": f"eq.{tercero.id}"}, {"rol": "ADMIN"})),
    ]
    for nombre, fn in casos:
        ok, det = rechazado(fn)
        registrar("Seguridad", nombre, ok, det)
        contar(True)

    # Acceso sin sesión.
    r = requests.post(f"{comun.URL}/rest/v1/rpc/buscar_reportes", timeout=30,
                      headers={"apikey": comun.ANON, "Content-Type": "application/json"},
                      json={"p_lat": CENTRO[0], "p_lng": CENTRO[1], "p_radio_m": 2000})
    registrar("Seguridad", "Buscar reportes sin iniciar sesión", r.status_code >= 400, f"HTTP {r.status_code}")
    contar(True)

    # Fotos: visibles mientras el reporte está activo; no después de ocultarlo.
    ruta = f"{b.id}/{hallazgo}/1.jpg"
    visible = tercero.bajar_foto(ruta).status_code
    registrar("Seguridad", "Ver la foto de un reporte activo", visible == 200, f"HTTP {visible}")
    sql(f"update public.reporte set estado = 'OCULTO' where id = '{hallazgo}'")
    # El CDN de Storage guarda una copia privada por usuario: quien ya vio la foto puede
    # recibirla desde caché un tiempo, pero nadie más. Se prueba con una cuenta nueva.
    cuarto = crear_usuario("Cuarto de prueba", f"cuarto@{DOMINIO_PRUEBA}")
    oculta = cuarto.bajar_foto(ruta)
    registrar("Seguridad", "Ver la foto de un reporte oculto (otra cuenta, aun con la foto en caché)",
              oculta.status_code >= 400, f"HTTP {oculta.status_code}, caché {oculta.headers.get('cf-cache-status')}")
    propia = b.bajar_foto(ruta).status_code
    registrar("Seguridad", "El autor sigue viendo la foto de su reporte oculto", propia == 200, f"HTTP {propia}")
    contar(True), contar(True), contar(True)

    # El mapa no expone coordenadas exactas: la vista solo trae la zona aproximada (≤ 250 m).
    vis = tercero.get("reporte_visible", id=f"eq.{perdida}", select="*")
    campos = set(vis[0].keys()) if vis else set()
    registrar("Seguridad", "La vista pública no incluye la ubicación exacta",
              bool(vis) and "ubicacion" not in campos and "usuario_id" not in campos,
              "columnas de ubicación: " + ", ".join(sorted(c for c in campos if "lat" in c or "lng" in c or "geo" in c)))
    exacta = a.rpc("mi_ubicacion_exacta", p_reporte_id=perdida)
    exacta = exacta[0] if isinstance(exacta, list) else exacta
    d = 111_320 * math.hypot(float(vis[0]["lat_aprox"]) - lat,
                             (float(vis[0]["lng_aprox"]) - lng) * math.cos(math.radians(lat))) if vis else -1
    registrar("Seguridad", "La zona publicada queda a 250 m o menos del punto real", 0 <= d <= 250,
              f"desplazamiento {d:.0f} m; el autor sí recupera su punto exacto: {exacta is not None}")
    contar(True), contar(True)


# --- 3. Concurrencia e idempotencia ---------------------------------------------------

def pruebas_concurrencia(a: Usuario, b: Usuario, admin_tmp: Usuario):
    print("\n3. Concurrencia e idempotencia (Tabla 22)")

    # 3.1 Pérdida y hallazgo compatibles publicados al mismo tiempo: exactamente una coincidencia.
    pares = 10
    correctos = 0
    for i in range(pares):
        lat, lng = punto(*CENTRO, 3000)
        barrera = threading.Barrier(2)
        ids: dict[str, str] = {}

        def lanzar(u, tipo, la, ln):
            barrera.wait()
            try:
                ids[tipo] = publicar(u, tipo, la, ln, con_foto=(tipo == "HALLAZGO"))
                contar(True)
            except Exception as e:  # noqa: BLE001
                contar(False)
                ids[tipo] = f"error: {e}"

        hilos = [threading.Thread(target=lanzar, args=(a, "PERDIDA", lat, lng)),
                 threading.Thread(target=lanzar, args=(b, "HALLAZGO", *punto(lat, lng, 200)))]
        [h.start() for h in hilos]
        [h.join() for h in hilos]
        if "error" in ids.get("PERDIDA", "error") or "error" in ids.get("HALLAZGO", "error"):
            continue
        filas = sql("select count(*) n from public.coincidencia "
                    f"where reporte_perdida_id = '{ids['PERDIDA']}' and reporte_hallazgo_id = '{ids['HALLAZGO']}'")
        if int(filas[0]["n"]) == 1:
            correctos += 1
    registrar("Concurrencia", f"Publicaciones simultáneas compatibles ({pares} pares)", correctos == pares,
              f"{correctos}/{pares} pares con exactamente una coincidencia")

    # 3.2 Doble confirmación simultánea: una sola conversación, el mismo id para ambos.
    lat, lng = punto(*CENTRO, 3000)
    p = publicar(a, "PERDIDA", lat, lng, con_foto=False)
    h = publicar(b, "HALLAZGO", *punto(lat, lng, 200))
    cid = coincidencia_par(p, h)["id"]
    with ThreadPoolExecutor(5) as ex:
        respuestas = list(ex.map(lambda _: a.rpc("confirmar_coincidencia", p_id=cid), range(5)))
    n = int(sql(f"select count(*) n from public.conversacion where coincidencia_id = '{cid}'")[0]["n"])
    registrar("Concurrencia", "Cinco confirmaciones simultáneas de la misma coincidencia",
              n == 1 and len(set(respuestas)) == 1, f"{n} conversación; ids devueltos distintos: {len(set(respuestas))}")
    for _ in respuestas:
        contar(True)

    # 3.3 Idempotencia: confirmar otra vez devuelve la misma conversación.
    otra = a.rpc("confirmar_coincidencia", p_id=cid)
    registrar("Idempotencia", "Confirmar de nuevo devuelve la conversación existente", otra == respuestas[0], "")
    contar(True)

    # 3.4 Confirmación mientras un ADMIN oculta el reporte del hallazgo (10 intentos).
    coherentes = 0
    intentos = 10
    for _ in range(intentos):
        lat, lng = punto(*CENTRO, 3000)
        p = publicar(a, "PERDIDA", lat, lng, con_foto=False)
        h = publicar(b, "HALLAZGO", *punto(lat, lng, 200))
        cid = coincidencia_par(p, h)["id"]
        sql(f"insert into public.denuncia (reporte_id, denunciante_id, motivo) values ('{h}', '{a.id}', 'FALSA')")
        barrera = threading.Barrier(2)

        def confirmar():
            barrera.wait()
            try:
                a.rpc("confirmar_coincidencia", p_id=cid)
            except ErrorApi:
                pass  # NO_DISPONIBLE es un resultado válido

        def ocultar():
            barrera.wait()
            admin_tmp.rpc("resolver_denuncia", p_reporte_id=h, p_acepta=True, p_accion="OCULTAR")

        hilos = [threading.Thread(target=confirmar), threading.Thread(target=ocultar)]
        [x.start() for x in hilos]
        [x.join() for x in hilos]
        e = sql(f"select c.estado, (select count(*) from public.conversacion v where v.coincidencia_id = c.id) n "
                f"from public.coincidencia c where c.id = '{cid}'")[0]
        # Válido: confirmada antes de ocultar (1 chat) o descartada por el ocultamiento (0 chats).
        if (e["estado"] == "CONFIRMADA" and int(e["n"]) == 1) or (e["estado"] == "DESCARTADA" and int(e["n"]) == 0):
            coherentes += 1
        contar(True), contar(True)
    registrar("Concurrencia", f"Confirmar mientras se oculta el reporte ({intentos} intentos)", coherentes == intentos,
              f"{coherentes}/{intentos} terminaron en un estado coherente")

    # 3.5 Reintento del webhook: el push sale una sola vez (notificada_en).
    secreto = secreto_webhook()
    lat, lng = punto(*CENTRO, 3000)
    p = publicar(a, "PERDIDA", lat, lng, con_foto=False)
    h = publicar(b, "HALLAZGO", *punto(lat, lng, 200))
    c = comun.esperar(lambda: (x := coincidencia_par(p, h, 1)) and x["notificada_en"] and x, 15)
    if c:
        r = llamar_funcion({"tipo": "COINCIDENCIA", "id": c["id"]}, secreto)
        cuerpo = r.json() if r.ok else {}
        omitida = cuerpo.get("resultado", {}).get("omitida") == "ya notificada"
        registrar("Idempotencia", "Reintento del webhook no repite la notificación", omitida, json.dumps(cuerpo)[:120])
        contar(r.ok)
    else:
        registrar("Idempotencia", "Reintento del webhook no repite la notificación", False, "la coincidencia no se marcó como notificada")
        contar(False)

    # 3.6 Descartar es definitivo: renovar el reporte no la vuelve a proponer.
    lat, lng = punto(*CENTRO, 3000)
    p = publicar(a, "PERDIDA", lat, lng, con_foto=False)
    h = publicar(b, "HALLAZGO", *punto(lat, lng, 200))
    cid = coincidencia_par(p, h)["id"]
    a.rpc("descartar_coincidencia", p_id=cid)
    a.rpc("renovar_reporte", p_reporte_id=p)
    time.sleep(2)
    filas = sql("select estado from public.coincidencia "
                f"where reporte_perdida_id = '{p}' and reporte_hallazgo_id = '{h}'")
    registrar("Idempotencia", "Una coincidencia descartada no vuelve tras renovar el reporte",
              [x["estado"] for x in filas] == ["DESCARTADA"], f"{[x['estado'] for x in filas]}")
    contar(True)


# --- 4. Notificaciones ----------------------------------------------------------------

def pruebas_notificaciones(a: Usuario, b: Usuario):
    print("\n4. Webhook y notificaciones push")
    secreto = secreto_webhook()
    r = llamar_funcion({"tipo": "COINCIDENCIA", "id": str(uuid.uuid4())}, None)
    registrar("Notificaciones", "La función rechaza llamadas sin secreto", r.status_code == 401, f"HTTP {r.status_code}")
    r = llamar_funcion({"tipo": "COINCIDENCIA", "id": str(uuid.uuid4())}, "secreto-incorrecto")
    registrar("Notificaciones", "La función rechaza un secreto incorrecto", r.status_code == 401, f"HTTP {r.status_code}")
    contar(True), contar(True)

    # Un token que FCM no reconoce se elimina al primer intento de envío.
    falso = "token-invalido-" + uuid.uuid4().hex
    a.rpc("registrar_dispositivo", p_token=falso)
    lat, lng = punto(*CENTRO, 3000)
    p = publicar(a, "PERDIDA", lat, lng, con_foto=False)
    h = publicar(b, "HALLAZGO", *punto(lat, lng, 200))
    c = comun.esperar(lambda: (x := coincidencia_par(p, h, 1)) and x["notificada_en"] and x, 20)
    quedan = comun.esperar(lambda: int(sql(f"select count(*) n from public.dispositivo where token_fcm = '{falso}'")[0]["n"]) == 0, 10)
    registrar("Notificaciones", "El webhook notifica la coincidencia (notificada_en)", bool(c), "")
    registrar("Notificaciones", "Un token FCM inválido se elimina tras el envío", bool(quedan), "")
    contar(bool(c)), contar(bool(quedan))

    # Mensaje de chat: el webhook llega a la función y responde 200.
    conv = a.rpc("confirmar_coincidencia", p_id=c["id"])
    antes = int(sql("select coalesce(max(id), 0) m from net._http_response")[0]["m"])
    b.insertar("mensaje", {"conversacion_id": conv, "emisor_id": b.id, "contenido": "Hola, la tengo conmigo."})
    resp = comun.esperar(lambda: sql(f"select status_code from net._http_response where id > {antes}"), 15)
    ok = bool(resp) and all(int(x["status_code"]) == 200 for x in resp)
    registrar("Notificaciones", "El webhook de mensajes responde 200", ok, f"{[x['status_code'] for x in resp or []]}")
    contar(ok)


# --- 5. Rendimiento -------------------------------------------------------------------

def sembrar_reportes(usuarios: list[Usuario], n: int = 500):
    """Inserta n reportes activos distribuidos en San Fernando, sin disparar coincidencias:
    las pérdidas son de perros y los hallazgos de gatos, así no se cruzan entre sí."""
    filas = []
    for i in range(n):
        u = usuarios[i % len(usuarios)]
        lat, lng = punto(*CENTRO, 4500)
        perdida = i % 2 == 0
        filas.append(
            f"('{uuid.uuid4()}','{u.id}','{'PERDIDA' if perdida else 'HALLAZGO'}',{1 if perdida else 2},"
            f"{random.randint(1, 7)},{random.randint(1, 3)},null,'{random.choice(['MACHO', 'HEMBRA', 'DESCONOCIDO'])}',"
            f"{'null' if not perdida else repr('Simulada ' + str(i))},{'null' if perdida else 'false'},"
            f"now() - interval '{random.randint(1, 240)} hours',"
            f"extensions.st_setsrid(extensions.st_makepoint({lng},{lat}),4326)::extensions.geography)")
    for k in range(0, n, 100):
        sql("insert into public.reporte (id, usuario_id, tipo, especie_id, color_id, tamano_id, raza_id, sexo, "
            "nombre_mascota, con_responsable, fecha_evento, ubicacion) values " + ",".join(filas[k:k + 100]))


def pruebas_rendimiento(usuarios: list[Usuario]):
    print("\n5. Rendimiento (OE6): 50 búsquedas por radio sobre 500 reportes simulados")
    t0 = time.time()
    sembrar_reportes(usuarios, 500)
    activos = int(sql("select count(*) n from public.reporte where estado = 'ACTIVO'")[0]["n"])
    print(f"  500 reportes simulados en {time.time() - t0:.1f} s (activos en total: {activos})")

    lector = usuarios[0]
    tiempos, errores, encontrados = [], 0, []
    radios = [500, 1000, 2000, 3000, 5000]
    for i in range(50):
        lat, lng = punto(*CENTRO, 3000)
        filtros = {}
        if i % 3 == 1:
            filtros["p_especie_id"] = 1
        if i % 5 == 2:
            filtros["p_tipo"] = "HALLAZGO"
        inicio = time.perf_counter()
        try:
            r = lector.rpc("buscar_reportes", p_lat=lat, p_lng=lng, p_radio_m=radios[i % len(radios)], **filtros)
            tiempos.append(time.perf_counter() - inicio)
            encontrados.append(len(r))
            contar(True)
        except Exception:  # noqa: BLE001
            errores += 1
            tiempos.append(time.perf_counter() - inicio)
            contar(False)
    dentro = sum(1 for t in tiempos if t <= 3.0)
    p95 = sorted(tiempos)[int(len(tiempos) * 0.95) - 1]
    registrar("Rendimiento", "Búsquedas por radio en 3 s o menos (meta ≥ 90 %)", dentro / len(tiempos) >= 0.9,
              f"{dentro}/50 ({dentro * 2} %); mediana {statistics.median(tiempos) * 1000:.0f} ms, "
              f"p95 {p95 * 1000:.0f} ms, máx {max(tiempos) * 1000:.0f} ms; {errores} errores; "
              f"{statistics.mean(encontrados):.0f} reportes por búsqueda en promedio")
    return {"tiempos_ms": [round(t * 1000, 1) for t in tiempos], "encontrados": encontrados}


# --- Principal --------------------------------------------------------------------------

def limpiar():
    """Borra cuentas de prueba (con sus reportes, en cascada) y sus fotos en Storage."""
    nombres = [x["name"] for x in sql(
        "select o.name from storage.objects o join auth.users u on o.name like u.id::text || '/%' "
        f"where o.bucket_id = 'fotos' and u.email like '%@{DOMINIO_PRUEBA}'")]
    comun.borrar_fotos(nombres)
    n = comun.borrar_usuarios_prueba()
    print(f"\nLimpieza: {n} cuentas de prueba eliminadas.")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--conservar", action="store_true")
    args = ap.parse_args()
    random.seed(2026)
    inicio = datetime.now(timezone.utc)

    print("Preparando cuentas de prueba…")
    limpiar()
    a = crear_usuario("Dueña de prueba", f"duena@{DOMINIO_PRUEBA}")
    b = crear_usuario("Vecino de prueba", f"vecino@{DOMINIO_PRUEBA}")
    admin_tmp = crear_usuario("Moderador de prueba", f"moderador@{DOMINIO_PRUEBA}")
    sql(f"update public.perfil set rol = 'ADMIN' where id = '{admin_tmp.id}'")
    extras = [crear_usuario(f"Simulación {i}", f"sim{i}@{DOMINIO_PRUEBA}") for i in range(5)]

    rendimiento = {}
    try:
        pruebas_puntaje()
        pruebas_seguridad(a, b, admin_tmp)
        pruebas_concurrencia(a, b, admin_tmp)
        pruebas_notificaciones(a, b)
        # Se cierran los reportes de las pruebas anteriores para que la simulación no los cruce.
        sql(f"update public.reporte set estado = 'OCULTO' where usuario_id in ('{a.id}', '{b.id}') and estado = 'ACTIVO'")
        rendimiento = pruebas_rendimiento(extras)
    finally:
        if not args.conservar:
            limpiar()

    tasa = operaciones["errores"] / max(1, operaciones["total"])
    registrar("Estabilidad", "Operaciones con error (meta ≤ 5 %)", tasa <= 0.05,
              f"{operaciones['errores']} de {operaciones['total']} ({tasa * 100:.1f} %)")

    aprobadas = sum(r["ok"] for r in resultados)
    print(f"\nResumen: {aprobadas}/{len(resultados)} pruebas aprobadas.")
    salida = AQUI / "resultados"
    salida.mkdir(exist_ok=True)
    archivo = salida / f"resultados_{inicio:%Y%m%d_%H%M%S}.json"
    archivo.write_text(json.dumps({
        "fecha": inicio.isoformat(), "aprobadas": aprobadas, "total": len(resultados),
        "operaciones": operaciones, "pruebas": resultados, "rendimiento": rendimiento,
    }, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"Resultados en {archivo}")


if __name__ == "__main__":
    main()
