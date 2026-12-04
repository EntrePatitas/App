"""Utilidades compartidas por las pruebas del backend de EntrePatitas.

Las credenciales NO están en el repositorio. Se leen de variables de entorno
(SUPABASE_URL, SUPABASE_ANON_KEY, SUPABASE_SECRET_KEY) o, si no existen, del archivo
indicado en ENTREPATITAS_CREDENCIALES (por defecto ../Credenciales/Supabase.md,
junto a la carpeta del repositorio).
"""

from __future__ import annotations

import os
import re
import time
import uuid
from dataclasses import dataclass
from pathlib import Path

import requests

RAIZ = Path(__file__).resolve().parents[2]
CREDENCIALES = Path(os.environ.get("ENTREPATITAS_CREDENCIALES", RAIZ.parent / "Credenciales" / "Supabase.md"))

# Centro de San Fernando (Plaza de Armas) y radio del área de servicio.
CENTRO = (-34.5855, -70.9890)
DOMINIO_PRUEBA = "pruebas.entrepatitas.cl"
CLAVE_PRUEBA = "prueba2026"


def _leer_md(ruta: Path) -> dict[str, str]:
    datos: dict[str, str] = {}
    if not ruta.exists():
        return datos
    for linea in ruta.read_text(encoding="utf-8").splitlines():
        m = re.match(r"\s*([^:]+):\s*(\S.*)$", linea)
        if m:
            datos[m.group(1).strip().lower()] = m.group(2).strip()
    return datos


_md = _leer_md(CREDENCIALES)
URL = os.environ.get("SUPABASE_URL") or _md.get("url", "")
ANON = os.environ.get("SUPABASE_ANON_KEY") or _md.get("publishable key", "")
SECRETA = os.environ.get("SUPABASE_SECRET_KEY") or _md.get("s_key", "")
TOKEN_GESTION = os.environ.get("SUPABASE_ACCESS_TOKEN") or _md.get("acc_token", "")
if not (URL and ANON and SECRETA):
    raise SystemExit("Faltan credenciales de Supabase (ver docstring de comun.py).")
URL = URL.rstrip("/")
# El archivo de credenciales guarda la URL del panel; la API vive en <ref>.supabase.co.
_ref = re.search(r"/project/([a-z0-9]{20})", URL)
if _ref:
    URL = f"https://{_ref.group(1)}.supabase.co"
REF = re.match(r"https://([a-z0-9]+)\.supabase\.co", URL).group(1)


class ErrorApi(Exception):
    def __init__(self, estado: int, cuerpo: str):
        super().__init__(f"{estado}: {cuerpo[:300]}")
        self.estado = estado
        self.cuerpo = cuerpo


def _revisar(r: requests.Response):
    if r.status_code >= 400:
        raise ErrorApi(r.status_code, r.text)
    if not r.content:
        return None
    try:
        return r.json()
    except ValueError:
        return r.text


# --- Administración (clave secreta: solo para preparar y limpiar datos de prueba) -----------

def _admin_headers() -> dict[str, str]:
    return {"apikey": SECRETA, "Authorization": f"Bearer {SECRETA}", "Content-Type": "application/json"}


def crear_usuario(nombre: str, correo: str | None = None, clave: str = CLAVE_PRUEBA) -> "Usuario":
    correo = correo or f"{uuid.uuid4().hex[:10]}@{DOMINIO_PRUEBA}"
    r = requests.post(f"{URL}/auth/v1/admin/users", headers=_admin_headers(), timeout=30, json={
        "email": correo, "password": clave, "email_confirm": True,
        "user_metadata": {"nombre_visible": nombre},
    })
    if r.status_code == 422 and "already" in r.text:
        pass  # ya existe: se reutiliza
    else:
        _revisar(r)
    return Usuario.entrar(correo, clave)


def borrar_usuarios_prueba() -> int:
    """Elimina las cuentas del dominio de pruebas (sus reportes se borran en cascada)."""
    borrados = 0
    pagina = 1
    while True:
        r = requests.get(f"{URL}/auth/v1/admin/users", headers=_admin_headers(),
                         params={"page": pagina, "per_page": 200}, timeout=30)
        usuarios = _revisar(r)["users"]
        if not usuarios:
            break
        for u in usuarios:
            if (u.get("email") or "").endswith("@" + DOMINIO_PRUEBA):
                _revisar(requests.delete(f"{URL}/auth/v1/admin/users/{u['id']}", headers=_admin_headers(), timeout=30))
                borrados += 1
        pagina += 1
    return borrados


def sql(consulta: str) -> list:
    """Ejecuta SQL como administrador de la base (API de gestión). Solo para verificar y preparar pruebas."""
    for intento in range(6):
        r = requests.post(f"https://api.supabase.com/v1/projects/{REF}/database/query", timeout=60,
                          headers={"Authorization": f"Bearer {TOKEN_GESTION}", "Content-Type": "application/json"},
                          json={"query": consulta})
        if r.status_code != 429:
            break
        time.sleep(2 * (intento + 1))  # límite de solicitudes de la API de gestión
    return _revisar(r)


def borrar_fotos(nombres: list[str]):
    """Elimina objetos del bucket de fotos con la API de Storage (no se borran por SQL)."""
    for k in range(0, len(nombres), 100):
        _revisar(requests.delete(f"{URL}/storage/v1/object/fotos", headers=_admin_headers(),
                                 json={"prefixes": nombres[k:k + 100]}, timeout=60))


# --- Usuario autenticado (clave pública + JWT: sujeto a RLS, como la app) ------------------

@dataclass
class Usuario:
    correo: str
    id: str
    token: str

    @staticmethod
    def entrar(correo: str, clave: str = CLAVE_PRUEBA) -> "Usuario":
        r = requests.post(f"{URL}/auth/v1/token", params={"grant_type": "password"}, timeout=30,
                          headers={"apikey": ANON, "Content-Type": "application/json"},
                          json={"email": correo, "password": clave})
        d = _revisar(r)
        return Usuario(correo, d["user"]["id"], d["access_token"])

    @property
    def headers(self) -> dict[str, str]:
        return {"apikey": ANON, "Authorization": f"Bearer {self.token}", "Content-Type": "application/json"}

    def rpc(self, nombre: str, **params):
        r = requests.post(f"{URL}/rest/v1/rpc/{nombre}", headers=self.headers, json=params, timeout=30)
        return _revisar(r)

    def get(self, tabla: str, **params):
        return _revisar(requests.get(f"{URL}/rest/v1/{tabla}", headers=self.headers, params=params, timeout=30))

    def insertar(self, tabla: str, fila: dict):
        h = self.headers | {"Prefer": "return=representation"}
        return _revisar(requests.post(f"{URL}/rest/v1/{tabla}", headers=h, json=fila, timeout=30))

    def actualizar(self, tabla: str, filtro: dict, cambios: dict):
        h = self.headers | {"Prefer": "return=representation"}
        return _revisar(requests.patch(f"{URL}/rest/v1/{tabla}", headers=h, params=filtro, json=cambios, timeout=30))

    def borrar(self, tabla: str, filtro: dict):
        h = self.headers | {"Prefer": "return=representation"}
        return _revisar(requests.delete(f"{URL}/rest/v1/{tabla}", headers=h, params=filtro, timeout=30))

    def subir_foto(self, ruta: str, datos: bytes):
        h = {"apikey": ANON, "Authorization": f"Bearer {self.token}", "Content-Type": "image/jpeg", "x-upsert": "true"}
        return _revisar(requests.post(f"{URL}/storage/v1/object/fotos/{ruta}", headers=h, data=datos, timeout=60))

    def bajar_foto(self, ruta: str) -> requests.Response:
        return requests.get(f"{URL}/storage/v1/object/authenticated/fotos/{ruta}",
                            headers={"apikey": ANON, "Authorization": f"Bearer {self.token}"}, timeout=30)


def esperar(condicion, segundos: float = 10, paso: float = 1.0):
    fin = time.time() + segundos
    while time.time() < fin:
        valor = condicion()
        if valor:
            return valor
        time.sleep(paso)
    return condicion()
