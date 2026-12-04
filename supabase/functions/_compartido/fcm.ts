// Envío de notificaciones push con la API HTTP v1 de Firebase Cloud Messaging.
// Las credenciales (cuenta de servicio) viven solo en el servidor, como secreto
// FCM_SERVICE_ACCOUNT de la Edge Function (Informe 2, Tabla 16).

interface CuentaServicio {
  project_id: string;
  client_email: string;
  private_key: string;
  token_uri: string;
}

export interface MensajePush {
  titulo: string;
  cuerpo: string;
  canal: "coincidencias" | "mensajes" | "reportes";
  datos: Record<string, string>;
  etiqueta?: string; // agrupa notificaciones del mismo chat o coincidencia
}

let cuenta: CuentaServicio | null = null;
let tokenAcceso: { valor: string; vence: number } | null = null;

function obtenerCuenta(): CuentaServicio {
  if (!cuenta) {
    const crudo = Deno.env.get("FCM_SERVICE_ACCOUNT");
    if (!crudo) throw new Error("Falta el secreto FCM_SERVICE_ACCOUNT");
    cuenta = JSON.parse(crudo) as CuentaServicio;
  }
  return cuenta;
}

function base64url(datos: Uint8Array | string): string {
  const bytes = typeof datos === "string" ? new TextEncoder().encode(datos) : datos;
  let binario = "";
  for (const b of bytes) binario += String.fromCharCode(b);
  return btoa(binario).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function firmarJwt(c: CuentaServicio): Promise<string> {
  const ahora = Math.floor(Date.now() / 1000);
  const cabecera = base64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const reclamos = base64url(JSON.stringify({
    iss: c.client_email,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: c.token_uri,
    iat: ahora,
    exp: ahora + 3600,
  }));
  const pem = c.private_key.replace(/-----[^-]+-----/g, "").replace(/\s+/g, "");
  const der = Uint8Array.from(atob(pem), (x) => x.charCodeAt(0));
  const llave = await crypto.subtle.importKey(
    "pkcs8", der, { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const firma = await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5", llave, new TextEncoder().encode(`${cabecera}.${reclamos}`));
  return `${cabecera}.${reclamos}.${base64url(new Uint8Array(firma))}`;
}

async function obtenerTokenAcceso(): Promise<string> {
  if (tokenAcceso && tokenAcceso.vence > Date.now() + 60_000) return tokenAcceso.valor;
  const c = obtenerCuenta();
  const respuesta = await fetch(c.token_uri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: await firmarJwt(c),
    }),
  });
  if (!respuesta.ok) throw new Error(`OAuth de Google: ${respuesta.status} ${await respuesta.text()}`);
  const json = await respuesta.json();
  tokenAcceso = { valor: json.access_token, vence: Date.now() + json.expires_in * 1000 };
  return tokenAcceso.valor;
}

/** Envía el mensaje a un token. Devuelve false si el token ya no es válido. */
export async function enviarPush(token: string, m: MensajePush): Promise<boolean> {
  const c = obtenerCuenta();
  const respuesta = await fetch(
    `https://fcm.googleapis.com/v1/projects/${c.project_id}/messages:send`,
    {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${await obtenerTokenAcceso()}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        message: {
          token,
          notification: { title: m.titulo, body: m.cuerpo },
          data: { ...m.datos, titulo: m.titulo, cuerpo: m.cuerpo, canal: m.canal },
          android: {
            priority: "high",
            notification: {
              channel_id: m.canal,
              tag: m.etiqueta,
              color: "#1F2A6B",
              icon: "ic_notificacion",
            },
          },
        },
      }),
    },
  );
  if (respuesta.ok) return true;
  const texto = await respuesta.text();
  const tokenInvalido = respuesta.status === 404 || texto.includes("UNREGISTERED") ||
    (texto.includes("INVALID_ARGUMENT") && texto.toLowerCase().includes("registration token"));
  if (tokenInvalido) {
    return false;
  }
  throw new Error(`FCM: ${respuesta.status} ${texto}`);
}
