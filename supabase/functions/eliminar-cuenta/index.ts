// Edge Function eliminar-cuenta (Informe 2, Tabla 23; RF-17).
// Se invoca desde la aplicación o desde la página web, con la sesión del usuario.
// Borra las fotos del bucket y la cuenta; los datos se eliminan en cascada.

import { createClient } from "npm:@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const admin = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  { auth: { persistSession: false } },
);

async function rutasDelUsuario(usuarioId: string): Promise<string[]> {
  const rutas: string[] = [];
  const { data: carpetas, error } = await admin.storage.from("fotos").list(usuarioId, { limit: 1000 });
  if (error) throw error;
  for (const carpeta of carpetas ?? []) {
    // Las carpetas no tienen id; los archivos sueltos sí.
    if (carpeta.id) {
      rutas.push(`${usuarioId}/${carpeta.name}`);
      continue;
    }
    const { data: archivos, error: e2 } = await admin.storage.from("fotos")
      .list(`${usuarioId}/${carpeta.name}`, { limit: 100 });
    if (e2) throw e2;
    for (const a of archivos ?? []) rutas.push(`${usuarioId}/${carpeta.name}/${a.name}`);
  }
  return rutas;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return new Response("Método no permitido", { status: 405, headers: cors });

  const jwt = (req.headers.get("Authorization") ?? "").replace(/^Bearer\s+/i, "");
  const { data: sesion, error: errorSesion } = await admin.auth.getUser(jwt);
  if (errorSesion || !sesion?.user) {
    return Response.json({ ok: false, error: "Sesión no válida" }, { status: 401, headers: cors });
  }
  const usuarioId = sesion.user.id;

  try {
    const rutas = await rutasDelUsuario(usuarioId);
    for (let i = 0; i < rutas.length; i += 100) {
      const { error } = await admin.storage.from("fotos").remove(rutas.slice(i, i + 100));
      if (error) throw error;
    }
    // perfil, reportes, fotos, etiquetas, coincidencias, conversaciones, mensajes,
    // denuncias y dispositivos se eliminan en cascada (ON DELETE CASCADE).
    const { error } = await admin.auth.admin.deleteUser(usuarioId);
    if (error) throw error;
    return Response.json({ ok: true, fotos_eliminadas: rutas.length }, { headers: cors });
  } catch (e) {
    console.error("eliminar-cuenta", e);
    return Response.json({ ok: false, error: String(e) }, { status: 500, headers: cors });
  }
});
