"""Pruebas de aceptación de EntrePatitas contra el proyecto de Supabase.

Cada caso (PA-xx) comprueba el criterio de aceptación de un requerimiento del Informe 2
(Tablas 3 y 4) usando la misma API que la aplicación: sesión de usuario, RLS y RPC.
Complementa a pruebas_backend.py, que cubre puntaje, seguridad, concurrencia y rendimiento.

Uso:  python pruebas_aceptacion.py             (crea datos de prueba y los borra al terminar)
      python pruebas_aceptacion.py --conservar (no borra los datos de prueba)
"""

from __future__ import annotations

import argparse
import json
import time
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path

import requests

import comun
from comun import ANON, CENTRO, DOMINIO_PRUEBA, ErrorApi, Usuario, crear_usuario, sql

AQUI = Path(__file__).parent
FOTO = (AQUI / "fotos" / "hallazgo.jpg").read_bytes()
resultados: list[dict] = []


def registrar(caso: str, requerimiento: str, nombre: str, esperado: str, ok: bool, obtenido: str):
    resultados.append({"caso": caso, "requerimiento": requerimiento, "nombre": nombre,
                       "esperado": esperado, "obtenido": obtenido, "aprobada": ok})
    print(f"  [{'OK ' if ok else 'FALLA'}] {caso} {nombre}: {obtenido}")


def error_de(fn) -> str | None:
    """Código del error que devuelve la operación, o None si se permitió."""
    try:
        fn()
    except ErrorApi as e:
        try:
            cuerpo = json.loads(e.cuerpo)
            return cuerpo.get("message") or cuerpo.get("msg") or cuerpo.get("error_code") or str(e.estado)
        except ValueError:
            return str(e.estado)
    return None


def ahora(horas: float = 0) -> str:
    return (datetime.now(timezone.utc) - timedelta(hours=horas)).isoformat()


def publicar(u: Usuario, tipo: str, lat: float, lng: float, *, especie=1, color=6, tamano=2, sexo="HEMBRA",
             responsable=True, fotos=1, etiquetas=("cafe",), nombre="Luna") -> str:
    rid = str(uuid.uuid4())
    rutas = []
    for i in range(fotos):
        ruta = f"{u.id}/{rid}/{i + 1}.jpg"
        u.subir_foto(ruta, FOTO)
        rutas.append(ruta)
    u.rpc("publicar_reporte", p_id=rid, p_tipo=tipo, p_especie_id=especie, p_color_id=color,
          p_tamano_id=tamano, p_raza_id=None, p_sexo=sexo,
          p_nombre_mascota=nombre if tipo == "PERDIDA" else None,
          p_con_responsable=responsable if tipo == "HALLAZGO" else None,
          p_fecha_evento=ahora(1), p_lat=lat, p_lng=lng, p_fotos=rutas,
          p_etiquetas=[{"etiqueta": e, "origen": "MLKIT"} for e in etiquetas])
    return rid


def estado(rid: str) -> str | None:
    filas = sql(f"select estado from public.reporte where id = '{rid}'")
    return filas[0]["estado"] if filas else None


def coincidencia(perdida: str, hallazgo: str, segundos: float = 10) -> dict | None:
    fin = time.time() + segundos
    while time.time() < fin:
        filas = sql("select id, estado, puntaje, notificada_en, contacto from public.coincidencia "
                    f"where reporte_perdida_id = '{perdida}' and reporte_hallazgo_id = '{hallazgo}'")
        if filas:
            return filas[0]
        time.sleep(0.25)
    return None


def desplazar(lat: float, lng: float, norte_m: float, este_m: float) -> tuple[float, float]:
    import math
    return lat + norte_m / 111_320, lng + este_m / (111_320 * math.cos(math.radians(lat)))


# --- Casos -----------------------------------------------------------------------------

def autenticacion():
    print("\nAutenticación y cuenta")
    correo = f"registro-{uuid.uuid4().hex[:8]}@{DOMINIO_PRUEBA}"
    alta = lambda: requests.post(f"{comun.URL}/auth/v1/signup", timeout=30,
                                 headers={"apikey": ANON, "Content-Type": "application/json"},
                                 json={"email": correo, "password": comun.CLAVE_PRUEBA,
                                       "data": {"nombre_visible": "Registro de prueba"}})
    r1 = alta()
    u = Usuario.entrar(correo) if r1.status_code == 200 else None
    perfil = u.rpc("estado_cuenta") if u else None
    registrar("PA-01", "RF-01", "Registrarse con correo y contraseña", "Cuenta y perfil creados",
              bool(perfil and perfil.get("rol") == "USUARIO"),
              f"HTTP {r1.status_code}; perfil con rol {perfil.get('rol') if perfil else '—'}")
    r2 = alta()
    registrar("PA-02", "RF-01", "Registrar un correo que ya existe", "Registro rechazado",
              r2.status_code >= 400, f"HTTP {r2.status_code} ({r2.json().get('error_code', '')})")
    r3 = requests.post(f"{comun.URL}/auth/v1/token", params={"grant_type": "password"}, timeout=30,
                       headers={"apikey": ANON, "Content-Type": "application/json"},
                       json={"email": correo, "password": "contraseña-incorrecta"})
    registrar("PA-03", "RF-01", "Iniciar sesión con una contraseña incorrecta", "Acceso denegado",
              r3.status_code >= 400, f"HTTP {r3.status_code}")


def publicacion(a: Usuario):
    print("\nPublicación de reportes")
    lat, lng = CENTRO
    base = dict(p_tipo="PERDIDA", p_especie_id=1, p_color_id=6, p_tamano_id=2, p_raza_id=None, p_sexo="HEMBRA",
                p_nombre_mascota="Luna", p_con_responsable=None, p_fecha_evento=ahora(1), p_lat=lat, p_lng=lng,
                p_fotos=[], p_etiquetas=[])
    e = error_de(lambda: a.rpc("publicar_reporte", **(base | {"p_id": str(uuid.uuid4()), "p_color_id": None})))
    registrar("PA-04", "RF-04", "Publicar una pérdida sin color", "Publicación rechazada", e is not None, f"rechazada: {e}")
    rid = str(uuid.uuid4())
    e = error_de(lambda: a.rpc("publicar_reporte", **(base | {"p_id": rid, "p_fotos": [f"{a.id}/{rid}/{i}.jpg" for i in range(1, 5)]})))
    registrar("PA-05", "RF-04", "Publicar una pérdida con 4 fotos", "Publicación rechazada", e is not None, f"rechazada: {e}")
    e = error_de(lambda: a.rpc("publicar_reporte", **(base | {"p_id": str(uuid.uuid4()), "p_tipo": "HALLAZGO",
                                                             "p_nombre_mascota": None, "p_con_responsable": True})))
    registrar("PA-06", "RF-05", "Publicar un hallazgo sin foto", "Publicación rechazada", e is not None, f"rechazada: {e}")
    e = error_de(lambda: a.rpc("publicar_reporte", **(base | {"p_id": str(uuid.uuid4()), "p_lat": -33.4489, "p_lng": -70.6693})))
    registrar("PA-07", "RNF-08", "Ubicar una pérdida en Santiago (fuera del área de servicio)", "Publicación rechazada",
              e is not None, f"rechazada: {e}")
    futura = (datetime.now(timezone.utc) + timedelta(days=2)).isoformat()
    e = error_de(lambda: a.rpc("publicar_reporte", **(base | {"p_id": str(uuid.uuid4()), "p_fecha_evento": futura})))
    registrar("PA-08", "RF-04", "Publicar una pérdida con fecha futura", "Publicación rechazada", e is not None, f"rechazada: {e}")

    rid = publicar(a, "PERDIDA", *desplazar(lat, lng, 300, 0), fotos=3)
    fila = sql(f"select estado, round(extract(epoch from caduca_en - creado_en) / 86400) as dias, "
               f"(select count(*) from public.foto where reporte_id = '{rid}') as fotos from public.reporte where id = '{rid}'")[0]
    registrar("PA-09", "RF-04", "Publicar una pérdida completa con 3 fotos", "Reporte ACTIVO por 30 días con 3 fotos",
              fila["estado"] == "ACTIVO" and int(fila["dias"]) == 30 and int(fila["fotos"]) == 3,
              f"{fila['estado']}, caduca en {fila['dias']} días, {fila['fotos']} fotos")
    return rid


def edicion(a: Usuario):
    print("\nEdición y eliminación")
    lat, lng = desplazar(*CENTRO, -400, 200)
    rid = publicar(a, "PERDIDA", lat, lng)
    a.rpc("editar_reporte", p_id=rid, p_especie_id=1, p_color_id=2, p_tamano_id=3, p_raza_id=None, p_sexo="MACHO",
          p_nombre_mascota="Toby", p_con_responsable=None, p_fecha_evento=ahora(2), p_lat=lat, p_lng=lng)
    f = sql(f"select color_id, tamano_id, nombre_mascota from public.reporte where id = '{rid}'")[0]
    registrar("PA-10", "RF-06", "Editar un reporte propio", "Cambios guardados",
              (f["color_id"], f["tamano_id"], f["nombre_mascota"]) == (2, 3, "Toby"),
              f"color {f['color_id']}, tamaño {f['tamano_id']}, nombre {f['nombre_mascota']}")
    # Igual que la app: DELETE con Prefer: return=minimal (el rol authenticated no lee todas las columnas).
    requests.delete(f"{comun.URL}/rest/v1/reporte", headers=a.headers | {"Prefer": "return=minimal"},
                    params={"id": f"eq.{rid}"}, timeout=30).raise_for_status()
    registrar("PA-11", "RF-06", "Eliminar un reporte propio", "El reporte deja de existir",
              estado(rid) is None, "eliminado" if estado(rid) is None else "sigue existiendo")


def busqueda(a: Usuario, b: Usuario):
    print("\nMapa, búsqueda y filtros")
    lat, lng = desplazar(*CENTRO, 1500, -1500)
    cerca = publicar(b, "HALLAZGO", *desplazar(lat, lng, 400, 0), color=6)
    lejos = publicar(b, "HALLAZGO", *desplazar(lat, lng, 3000, 0), color=6)
    gris = publicar(b, "HALLAZGO", *desplazar(lat, lng, -300, 0), color=3)
    cerrado = publicar(b, "HALLAZGO", *desplazar(lat, lng, 0, 300), color=6)
    sql(f"update public.reporte set estado = 'REENCONTRADO' where id = '{cerrado}'")

    t0 = time.perf_counter()
    en_1km = {r["id"] for r in a.rpc("buscar_reportes", p_lat=lat, p_lng=lng, p_radio_m=1000)}
    ms = (time.perf_counter() - t0) * 1000
    registrar("PA-12", "RF-11", "Ver reportes dentro de un radio de 1 km", "Aparece el reporte a 400 m y no el de 3 km",
              cerca in en_1km and lejos not in en_1km, f"a 400 m: {cerca in en_1km}; a 3 km: {lejos in en_1km}; {ms:.0f} ms")
    registrar("PA-13", "RF-09", "Un reporte reencontrado no aparece en el mapa", "Excluido de la búsqueda",
              cerrado not in en_1km, "excluido" if cerrado not in en_1km else "aparece")

    interp_marron = a.rpc("interpretar_busqueda", p_texto="perro marrón")
    interp_cafe = a.rpc("interpretar_busqueda", p_texto="perro café")
    registrar("PA-14", "RF-12", "Buscar «marrón» y «café»", "Ambas búsquedas se interpretan como el mismo color",
              interp_marron.get("color") == interp_cafe.get("color") == 6,
              f"marrón → color {interp_marron.get('color')}; café → color {interp_cafe.get('color')}")
    filtrados = a.rpc("buscar_reportes", p_lat=lat, p_lng=lng, p_radio_m=1000, p_color_id=interp_marron.get("color"))
    registrar("PA-15", "RF-12", "Filtrar por color café", "Todos los resultados son café; no aparece el gris",
              bool(filtrados) and all(r["color_id"] == 6 for r in filtrados) and gris not in {r["id"] for r in filtrados},
              f"{len(filtrados)} resultados, colores {sorted({r['color_id'] for r in filtrados})}")
    sin_sesion = requests.post(f"{comun.URL}/rest/v1/rpc/buscar_reportes", timeout=30,
                               headers={"apikey": ANON, "Content-Type": "application/json"},
                               json={"p_lat": lat, "p_lng": lng, "p_radio_m": 1000})
    registrar("PA-16", "RNF-01", "Ver el mapa sin iniciar sesión", "Acceso rechazado",
              sin_sesion.status_code >= 400, f"HTTP {sin_sesion.status_code}")


def match_y_chat(a: Usuario, b: Usuario, c: Usuario):
    print("\nCoincidencias, notificación y chat")
    lat, lng = desplazar(*CENTRO, -1800, 1800)
    perdida = publicar(a, "PERDIDA", lat, lng, nombre="Canela")
    antes = sql("select count(*) as n from public.coincidencia")[0]["n"]
    previa = b.rpc("previsualizar_coincidencias", p_especie_id=1, p_color_id=6, p_tamano_id=2, p_raza_id=None,
                   p_sexo="HEMBRA", p_fecha_evento=ahora(1), p_lat=lat + 0.002, p_lng=lng, p_etiquetas=["cafe"])
    despues = sql("select count(*) as n from public.coincidencia")[0]["n"]
    fila = next((p for p in previa if p["reporte_id"] == perdida), None)
    registrar("PA-17", "RF-13", "Revisar coincidencias antes de publicar un hallazgo",
              "Muestra la pérdida con puntaje ≥ 70 sin guardar coincidencias",
              fila is not None and float(fila["puntaje"]) >= 70 and antes == despues,
              f"puntaje {fila['puntaje'] if fila else '—'}; coincidencias guardadas: {despues - antes}")

    t0 = time.time()
    hallazgo = publicar(b, "HALLAZGO", lat + 0.002, lng, responsable=True)
    t_pub = time.time()
    c1 = coincidencia(perdida, hallazgo)
    t_coinc = time.time()
    notificada = None
    while c1 and time.time() - t_pub < 20:
        notificada = sql(f"select notificada_en from public.coincidencia where id = '{c1['id']}'")[0]["notificada_en"]
        if notificada:
            break
        time.sleep(0.25)
    t_notif = time.time()
    registrar("PA-18", "RF-14", "Notificar la coincidencia a las partes", "Coincidencia propuesta y marcada como notificada",
              bool(c1 and notificada),
              f"puntaje {c1['puntaje'] if c1 else '—'}; coincidencia a {t_coinc - t_pub:.1f} s y aviso a "
              f"{t_notif - t_pub:.1f} s de publicar (publicación {t_pub - t0:.1f} s)")
    tiempos = {"publicar_s": round(t_pub - t0, 2), "coincidencia_s": round(t_coinc - t_pub, 2),
               "notificacion_s": round(t_notif - t_pub, 2)}

    lista = a.rpc("listar_coincidencias")
    registrar("PA-19", "RF-19", "El chat no existe antes de confirmar", "Sin conversación hasta la confirmación",
              not sql(f"select 1 from public.conversacion where coincidencia_id = '{c1['id']}'") and any(
                  x.get("id") == c1["id"] for x in lista), "sin conversación; coincidencia visible para el dueño")
    conversacion = a.rpc("confirmar_coincidencia", p_id=c1["id"])
    registrar("PA-20", "RF-19", "Confirmar una coincidencia con un hallazgo con responsable", "Se crea la conversación",
              bool(conversacion), f"conversación {str(conversacion)[:8]}…")

    a.insertar("mensaje", {"conversacion_id": conversacion, "emisor_id": a.id, "contenido": "Hola, creo que es Canela"})
    b.insertar("mensaje", {"conversacion_id": conversacion, "emisor_id": b.id, "contenido": "La tengo en mi casa"})
    leidos_a = a.get("mensaje", conversacion_id=f"eq.{conversacion}", select="contenido")
    leidos_c = c.get("mensaje", conversacion_id=f"eq.{conversacion}", select="contenido")
    registrar("PA-21", "RF-15", "Conversar por chat privado", "Ambos leen los mensajes; un tercero no",
              len(leidos_a) == 2 and not leidos_c, f"participante lee {len(leidos_a)}; tercero lee {len(leidos_c)}")
    tel = sql("select count(*) as n from information_schema.columns where table_schema = 'public' "
              "and (column_name ilike '%telefono%' or column_name ilike '%celular%')")[0]["n"]
    registrar("PA-22", "RNF-02", "No se almacenan números telefónicos", "Ninguna columna de teléfono", tel == 0,
              f"{tel} columnas de teléfono o celular")

    otro = publicar(c, "HALLAZGO", lat - 0.001, lng, responsable=True)
    c_otro = coincidencia(perdida, otro)
    primero = a.rpc("marcar_reencontrado", p_reporte_id=perdida, p_coincidencia_id=c1["id"])
    pendiente = sql(f"select estado from public.reporte where id = '{hallazgo}'")[0]["estado"]
    registrar("PA-23a", "RF-09", "El dueño marca la entrega", "Espera la confirmación de quien la encontró",
              primero == "ESPERANDO" and pendiente == "ACTIVO", f"respuesta {primero}; hallazgo {pendiente}")
    segundo = b.rpc("responder_entrega", p_id=c1["id"], p_confirma=True)
    est = sql(f"select (select estado from public.reporte where id = '{perdida}') as p, "
              f"(select estado from public.reporte where id = '{hallazgo}') as h, "
              f"(select estado from public.coincidencia where id = '{c_otro['id']}') as otra, "
              f"(select cerrada_en is not null from public.conversacion where id = '{conversacion}') as chat_cerrado"
              if c_otro else "select 1")[0]
    registrar("PA-23", "RF-09", "Quien la encontró confirma la entrega",
              "Cierra ambos reportes y el chat, y descarta las demás coincidencias",
              segundo == "COMPLETA" and bool(c_otro) and est.get("p") == "REENCONTRADO" and est.get("h") == "REENCONTRADO"
              and est.get("otra") == "DESCARTADA" and est.get("chat_cerrado") is True,
              f"pérdida {est.get('p')}, hallazgo {est.get('h')}, otra coincidencia {est.get('otra')}, "
              f"chat cerrado {est.get('chat_cerrado')}")
    mis = a.get("reporte_visible", id=f"eq.{perdida}", select="estado,es_mio")
    registrar("PA-24", "RF-16", "Ver un reporte cerrado en «Mis reportes»", "El autor lo ve con su estado",
              bool(mis) and mis[0]["estado"] == "REENCONTRADO" and mis[0]["es_mio"],
              f"{mis[0]['estado'] if mis else 'no visible'}")
    return tiempos


def avistamiento(a: Usuario, b: Usuario):
    print("\nAvistamientos y solicitud de contacto")
    lat, lng = desplazar(*CENTRO, 2500, 2500)
    perdida = publicar(a, "PERDIDA", lat, lng, nombre="Michi", especie=2, color=1, etiquetas=("blanco",))
    vista = publicar(b, "HALLAZGO", lat + 0.001, lng, especie=2, color=1, responsable=False, etiquetas=("blanco",))
    c1 = coincidencia(perdida, vista)
    ve_b = b.rpc("listar_coincidencias")
    registrar("PA-25", "RF-14", "Quien solo vio al animal no recibe la coincidencia", "No la ve hasta una solicitud de contacto",
              bool(c1) and not any(x.get("id") == c1["id"] for x in ve_b), "no la ve" if c1 else "sin coincidencia")
    conv = a.rpc("confirmar_coincidencia", p_id=c1["id"])
    registrar("PA-26", "RF-19", "Confirmar un avistamiento", "Se confirma sin crear chat", conv is None,
              "sin conversación" if conv is None else "creó conversación")
    a.rpc("solicitar_contacto", p_id=c1["id"])
    conv = b.rpc("responder_contacto", p_id=c1["id"], p_acepta=True)
    registrar("PA-27", "RF-19", "Aceptar la solicitud de contacto", "Se crea la conversación", bool(conv),
              "conversación creada" if conv else "sin conversación")

    perdida2 = publicar(a, "PERDIDA", lat - 0.003, lng, nombre="Nube", especie=2, color=1, etiquetas=("blanco",))
    vista2 = publicar(b, "HALLAZGO", lat - 0.0035, lng, especie=2, color=1, responsable=False, etiquetas=("blanco",))
    c2 = coincidencia(perdida2, vista2)
    a.rpc("confirmar_coincidencia", p_id=c2["id"])
    a.rpc("solicitar_contacto", p_id=c2["id"])
    conv2 = b.rpc("responder_contacto", p_id=c2["id"], p_acepta=False)
    conv_ids = {x.get("id") for x in a.rpc("listar_conversaciones")}
    hay = sql(f"select 1 from public.conversacion where coincidencia_id = '{c2['id']}'")
    registrar("PA-28", "RF-19", "Rechazar la solicitud de contacto", "No se abre el chat",
              conv2 is None and not hay, "sin conversación" if not hay else "creó conversación")


def caducidad(a: Usuario):
    print("\nCaducidad y renovación")
    rid = publicar(a, "PERDIDA", *desplazar(*CENTRO, 800, -800))
    sql(f"update public.reporte set caduca_en = now() - interval '1 minute' where id = '{rid}'")
    sql("select public.caducar_reportes()")
    registrar("PA-29", "RF-09", "Caducar un reporte con más de 30 días", "Estado CADUCADO", estado(rid) == "CADUCADO",
              f"estado {estado(rid)}")
    nueva = a.rpc("renovar_reporte", p_reporte_id=rid)
    dias = sql(f"select round(extract(epoch from caduca_en - now()) / 86400) as d from public.reporte where id = '{rid}'")[0]["d"]
    registrar("PA-30", "RF-09", "Renovar un reporte caducado", "Vuelve a ACTIVO por 30 días",
              estado(rid) == "ACTIVO" and int(dias) == 30, f"estado {estado(rid)}, vence en {dias} días")


def moderacion(a: Usuario, b: Usuario, admin: Usuario):
    print("\nDenuncias y moderación")
    rid = publicar(b, "HALLAZGO", *desplazar(*CENTRO, -900, -900))
    a.insertar("denuncia", {"reporte_id": rid, "denunciante_id": a.id, "motivo": "ESTAFA", "detalle": "Pide dinero"})
    d = sql(f"select motivo, estado from public.denuncia where reporte_id = '{rid}'")
    registrar("PA-31", "RF-10", "Denunciar una publicación", "Denuncia PENDIENTE con su motivo",
              bool(d) and d[0]["motivo"] == "ESTAFA" and d[0]["estado"] == "PENDIENTE",
              f"{d[0]['motivo']}, {d[0]['estado']}" if d else "sin denuncia")
    e = error_de(lambda: a.insertar("denuncia", {"reporte_id": rid, "denunciante_id": a.id, "motivo": "FALSA"}))
    registrar("PA-32", "RF-10", "Denunciar dos veces el mismo reporte", "Segunda denuncia rechazada", e is not None,
              f"rechazada: {e}")
    pendientes = admin.rpc("listar_denuncias")
    hasta = (datetime.now(timezone.utc) + timedelta(days=7)).isoformat()
    admin.rpc("resolver_denuncia", p_reporte_id=rid, p_acepta=True, p_accion="SUSPENDER", p_hasta=hasta)
    den = sql(f"select estado, accion, revisada_por is not null as revisada from public.denuncia where reporte_id = '{rid}'")[0]
    cuenta = b.rpc("estado_cuenta")
    registrar("PA-33", "RF-18", "Aceptar una denuncia y suspender la cuenta por 7 días",
              "Reporte oculto, denuncia registrada con revisor y cuenta suspendida",
              any(x.get("reporte_id") == rid for x in pendientes) and estado(rid) == "OCULTO"
              and den["estado"] == "ACEPTADA" and den["revisada"] and cuenta.get("suspendido") is True,
              f"reporte {estado(rid)}, denuncia {den['estado']} ({den['accion']}), suspendida {cuenta.get('suspendido')}")
    e = error_de(lambda: publicar(b, "HALLAZGO", *CENTRO))
    registrar("PA-34", "RF-18", "Una cuenta suspendida intenta publicar", "Operación rechazada", e is not None,
              f"rechazada: {e}")
    visible = a.get("reporte_visible", id=f"eq.{rid}", select="id")
    registrar("PA-35", "RF-18", "Un reporte oculto no se muestra a otros usuarios", "No visible", not visible,
              "no visible" if not visible else "visible")


def eliminar_cuenta():
    print("\nEliminación de la cuenta")
    u = crear_usuario("Cuenta a eliminar", f"eliminar-{uuid.uuid4().hex[:6]}@{DOMINIO_PRUEBA}")
    rid = publicar(u, "HALLAZGO", *desplazar(*CENTRO, 100, 100), fotos=2)
    r = requests.post(f"{comun.URL}/functions/v1/eliminar-cuenta", timeout=60,
                      headers={"apikey": ANON, "Authorization": f"Bearer {u.token}"})
    quedan = sql(f"select (select count(*) from public.reporte where usuario_id = '{u.id}') as reportes, "
                 f"(select count(*) from storage.objects where name like '{u.id}/%') as fotos, "
                 f"(select count(*) from auth.users where id = '{u.id}') as cuentas")[0]
    e = error_de(lambda: Usuario.entrar(u.correo))
    registrar("PA-36", "RF-17", "Eliminar la cuenta desde la aplicación",
              "Cuenta, reportes y fotos eliminados; no se puede volver a entrar",
              r.status_code == 200 and int(quedan["reportes"]) == 0 and int(quedan["fotos"]) == 0
              and int(quedan["cuentas"]) == 0 and e is not None,
              f"HTTP {r.status_code}; quedan {quedan['reportes']} reportes, {quedan['fotos']} fotos, "
              f"{quedan['cuentas']} cuentas; nuevo inicio de sesión rechazado: {e is not None}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--conservar", action="store_true")
    args = ap.parse_args()
    inicio = datetime.now(timezone.utc)
    print("Pruebas de aceptación de EntrePatitas")
    a = crear_usuario("Dueña de prueba", f"duena@{DOMINIO_PRUEBA}")
    b = crear_usuario("Vecino de prueba", f"vecino@{DOMINIO_PRUEBA}")
    c = crear_usuario("Tercero de prueba", f"tercero@{DOMINIO_PRUEBA}")
    admin = crear_usuario("Moderador de prueba", f"moderador@{DOMINIO_PRUEBA}")
    sql(f"update public.perfil set rol = 'ADMIN' where id = '{admin.id}'")
    tiempos = {}
    try:
        autenticacion()
        publicacion(a)
        edicion(a)
        busqueda(a, b)
        tiempos = match_y_chat(a, b, c)
        avistamiento(a, c)
        caducidad(a)
        moderacion(a, b, admin)
        eliminar_cuenta()
    finally:
        if not args.conservar:
            nombres = [x["name"] for x in sql(
                "select o.name from storage.objects o join auth.users u on o.name like u.id::text || '/%' "
                f"where o.bucket_id = 'fotos' and u.email like '%@{DOMINIO_PRUEBA}'")]
            comun.borrar_fotos(nombres)
            print(f"\nLimpieza: {comun.borrar_usuarios_prueba()} cuentas de prueba eliminadas.")
    aprobadas = sum(r["aprobada"] for r in resultados)
    print(f"\nResultado: {aprobadas} de {len(resultados)} pruebas de aceptación aprobadas.")
    salida = AQUI / "resultados" / f"aceptacion_{inicio:%Y%m%d_%H%M%S}.json"
    salida.parent.mkdir(exist_ok=True)
    salida.write_text(json.dumps({"inicio": inicio.isoformat(), "aprobadas": aprobadas, "total": len(resultados),
                                  "tiempos_coincidencia": tiempos, "resultados": resultados},
                                 ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"Detalle: {salida}")


if __name__ == "__main__":
    main()
