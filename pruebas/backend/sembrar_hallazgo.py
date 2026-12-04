"""Publica un hallazgo de prueba con otra cuenta, para ver una coincidencia en la app.

Uso:  python sembrar_hallazgo.py [ruta_foto.jpg] [--especie 1] [--color 6] [--tamano 2] [--sexo HEMBRA]
      [--lat -34.5880] [--lng -70.9860] [--avistamiento]

La cuenta de prueba se crea en el dominio pruebas.entrepatitas.cl; se borra con limpiar.py.
"""

import argparse
import json
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path

from comun import crear_usuario, sql, esperar, DOMINIO_PRUEBA

p = argparse.ArgumentParser()
p.add_argument("foto", nargs="?", default=str(Path(__file__).parent / "fotos" / "hallazgo.jpg"))
p.add_argument("--especie", type=int, default=1)
p.add_argument("--color", type=int, default=6)
p.add_argument("--tamano", type=int, default=2)
p.add_argument("--sexo", default="HEMBRA")
p.add_argument("--lat", type=float, default=-34.5880)
p.add_argument("--lng", type=float, default=-70.9860)
p.add_argument("--avistamiento", action="store_true", help="el animal no queda con quien lo reporta")
p.add_argument("--etiquetas", default="cafe")
a = p.parse_args()

vecina = crear_usuario("Vecina de prueba", f"vecina@{DOMINIO_PRUEBA}")
rid = str(uuid.uuid4())
ruta = f"{vecina.id}/{rid}/1.jpg"
vecina.subir_foto(ruta, Path(a.foto).read_bytes())
vecina.rpc(
    "publicar_reporte",
    p_id=rid, p_tipo="HALLAZGO", p_especie_id=a.especie, p_color_id=a.color, p_tamano_id=a.tamano,
    p_raza_id=None, p_sexo=a.sexo, p_nombre_mascota=None,
    p_con_responsable=not a.avistamiento,
    p_fecha_evento=(datetime.now(timezone.utc) - timedelta(hours=1)).isoformat(),
    p_lat=a.lat, p_lng=a.lng, p_fotos=[ruta],
    p_etiquetas=[{"etiqueta": e, "origen": "MLKIT"} for e in a.etiquetas.split(",") if e],
)
print("Reporte publicado:", rid)
coincidencias = esperar(lambda: sql(
    "select id, puntaje, distancia_m, estado from public.coincidencia "
    f"where reporte_perdida_id = '{rid}' or reporte_hallazgo_id = '{rid}'"), 8)
print("Coincidencias generadas:", json.dumps(coincidencias, indent=1))
