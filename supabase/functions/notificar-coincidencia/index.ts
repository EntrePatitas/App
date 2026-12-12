// Edge Function notificar-coincidencia (Informe 2, Tabla 23).
// La invocan los webhooks de la base de datos (pg_net) al crear una coincidencia,
// al cambiar una solicitud de contacto, al abrirse una conversación, al llegar un
// mensaje, al caducar un reporte y cuando una parte marca la entrega del animal. Marca notificada_en una sola vez y envía las
// notificaciones push mediante la API HTTP v1 de Firebase Cloud Messaging.

import { createClient, SupabaseClient } from "npm:@supabase/supabase-js@2";
import { enviarPush, MensajePush } from "../_compartido/fcm.ts";

type Evento =
  | { tipo: "COINCIDENCIA"; id: string }
  | { tipo: "CONTACTO"; id: string; contacto: "SOLICITADO" | "ACEPTADO" | "RECHAZADO" }
  | { tipo: "CONVERSACION"; id: string }
  | { tipo: "MENSAJE"; id: string }
  | { tipo: "CADUCADO"; reporte_id: string }
  | { tipo: "ENTREGA" | "ENTREGA_RECHAZADA"; id: string; por: "DUENO" | "HALLAZGO" };

interface Reporte {
  id: string;
  usuario_id: string;
  tipo: "PERDIDA" | "HALLAZGO";
  nombre_mascota: string | null;
  con_responsable: boolean | null;
  especie_id: number;
  sexo: string;
}

const db: SupabaseClient = createClient(
  Deno.env.get("SUPABASE_URL")!,
  Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,
  { auth: { persistSession: false } },
);

function nombreDe(r: Reporte): string {
  if (r.nombre_mascota) return r.nombre_mascota;
  const hembra = r.sexo === "HEMBRA";
  if (r.especie_id === 2) return hembra ? "tu gata" : "tu gato";
  return hembra ? "tu perra" : "tu perro";
}

async function reporte(id: string): Promise<Reporte> {
  const { data, error } = await db.from("reporte")
    .select("id, usuario_id, tipo, nombre_mascota, con_responsable, especie_id, sexo")
    .eq("id", id).single();
  if (error) throw error;
  return data as Reporte;
}

async function notificarUsuario(usuarioId: string, m: MensajePush): Promise<number> {
  const { data: dispositivos, error } = await db.from("dispositivo")
    .select("token_fcm").eq("usuario_id", usuarioId);
  if (error) throw error;
  let enviados = 0;
  for (const d of dispositivos ?? []) {
    const valido = await enviarPush(d.token_fcm, m);
    if (valido) enviados++;
    else await db.from("dispositivo").delete().eq("token_fcm", d.token_fcm);
  }
  return enviados;
}

async function coincidencia(id: string) {
  // Se marca una sola vez, aunque el webhook se reintente (Tabla 22).
  const { data, error } = await db.from("coincidencia")
    .update({ notificada_en: new Date().toISOString() })
    .eq("id", id).is("notificada_en", null)
    .select("id, reporte_perdida_id, reporte_hallazgo_id, puntaje");
  if (error) throw error;
  if (!data || data.length === 0) return { omitida: "ya notificada" };

  const c = data[0];
  const perdida = await reporte(c.reporte_perdida_id);
  const hallazgo = await reporte(c.reporte_hallazgo_id);
  const puntaje = Math.round(Number(c.puntaje));
  const datos = { destino: "coincidencia", id: c.id };

  // Siempre se notifica al dueño.
  let enviados = await notificarUsuario(perdida.usuario_id, {
    titulo: `Posible coincidencia con ${nombreDe(perdida)}`,
    cuerpo: `${hallazgo.con_responsable ? "Un hallazgo" : "Un avistamiento"} se parece en un ${puntaje} % a tu reporte. Revísalo.`,
    canal: "coincidencias",
    datos,
    etiqueta: `coincidencia-${c.id}`,
  });

  // A quien reportó el hallazgo, solo si se hizo responsable del animal.
  if (hallazgo.con_responsable) {
    enviados += await notificarUsuario(hallazgo.usuario_id, {
      titulo: "El animal que encontraste podría tener familia",
      cuerpo: `Un reporte de pérdida se parece en un ${puntaje} %. Te avisaremos si su familia lo confirma.`,
      canal: "coincidencias",
      datos,
      etiqueta: `coincidencia-${c.id}`,
    });
  }
  return { enviados };
}

async function contacto(id: string, estado: string) {
  const { data: c, error } = await db.from("coincidencia")
    .select("id, reporte_perdida_id, reporte_hallazgo_id").eq("id", id).single();
  if (error) throw error;
  const perdida = await reporte(c.reporte_perdida_id);
  const hallazgo = await reporte(c.reporte_hallazgo_id);
  const nombre = perdida.nombre_mascota ?? "una mascota";

  if (estado === "SOLICITADO") {
    return {
      enviados: await notificarUsuario(hallazgo.usuario_id, {
        titulo: `La familia de ${nombre} quiere hablar contigo`,
        cuerpo: "Confirmaron que el animal que viste podría ser su mascota. Tú decides si abres el chat.",
        canal: "coincidencias",
        datos: { destino: "solicitud", id: c.id },
        etiqueta: `coincidencia-${c.id}`,
      }),
    };
  }
  if (estado === "ACEPTADO") {
    const { data: cv } = await db.from("conversacion").select("id").eq("coincidencia_id", id).maybeSingle();
    return {
      enviados: await notificarUsuario(perdida.usuario_id, {
        titulo: "Aceptaron tu solicitud de contacto",
        cuerpo: `Ya puedes conversar con quien vio a ${nombre}.`,
        canal: "coincidencias",
        datos: cv ? { destino: "chat", id: cv.id } : { destino: "coincidencia", id: c.id },
        etiqueta: `coincidencia-${c.id}`,
      }),
    };
  }
  return {
    enviados: await notificarUsuario(perdida.usuario_id, {
      titulo: "No aceptaron la solicitud de contacto",
      cuerpo: "Puedes seguir buscando en la zona donde se vio al animal.",
      canal: "coincidencias",
      datos: { destino: "coincidencia", id: c.id },
      etiqueta: `coincidencia-${c.id}`,
    }),
  };
}

async function conversacion(id: string) {
  const { data: cv, error } = await db.from("conversacion")
    .select("id, coincidencia:coincidencia_id (reporte_perdida_id, reporte_hallazgo_id)")
    .eq("id", id).single();
  if (error) throw error;
  // deno-lint-ignore no-explicit-any
  const c = cv.coincidencia as any;
  const hallazgo = await reporte(c.reporte_hallazgo_id);
  // En los avistamientos el aviso ya salió con la respuesta a la solicitud de contacto.
  if (!hallazgo.con_responsable) return { omitida: "avistamiento" };
  const perdida = await reporte(c.reporte_perdida_id);
  return {
    enviados: await notificarUsuario(hallazgo.usuario_id, {
      titulo: `La familia de ${perdida.nombre_mascota ?? "la mascota"} confirmó que es su mascota`,
      cuerpo: "Ya pueden conversar por el chat para coordinar el reencuentro.",
      canal: "mensajes",
      datos: { destino: "chat", id: cv.id },
      etiqueta: `chat-${cv.id}`,
    }),
  };
}

async function mensaje(id: string) {
  const { data: m, error } = await db.from("mensaje")
    .select("id, contenido, emisor_id, conversacion_id, conversacion:conversacion_id (coincidencia:coincidencia_id (reporte_perdida_id, reporte_hallazgo_id))")
    .eq("id", id).single();
  if (error) throw error;
  // deno-lint-ignore no-explicit-any
  const c = (m.conversacion as any).coincidencia;
  const perdida = await reporte(c.reporte_perdida_id);
  const hallazgo = await reporte(c.reporte_hallazgo_id);
  const destinatario = m.emisor_id === perdida.usuario_id ? hallazgo.usuario_id : perdida.usuario_id;
  const titulo = m.emisor_id === perdida.usuario_id
    ? `Familia de ${perdida.nombre_mascota ?? "la mascota"}`
    : `Reencuentro de ${perdida.nombre_mascota ?? "tu mascota"}`;
  const texto = m.contenido.length > 120 ? `${m.contenido.slice(0, 117)}…` : m.contenido;
  return {
    enviados: await notificarUsuario(destinatario, {
      titulo,
      cuerpo: texto,
      canal: "mensajes",
      datos: { destino: "chat", id: m.conversacion_id },
      etiqueta: `chat-${m.conversacion_id}`,
    }),
  };
}

async function caducado(reporteId: string) {
  const r = await reporte(reporteId);
  const nombre = r.tipo === "PERDIDA" ? (r.nombre_mascota ?? "tu mascota") : "tu hallazgo";
  return {
    enviados: await notificarUsuario(r.usuario_id, {
      titulo: `Tu reporte de ${nombre} caducó`,
      cuerpo: "Ya no aparece en el mapa. Puedes renovarlo por 30 días más desde tu perfil.",
      canal: "reportes",
      datos: { destino: "reporte", id: r.id },
      etiqueta: `reporte-${r.id}`,
    }),
  };
}

// Una parte marcó la entrega (o rechazó la de la otra): se avisa a la otra parte.
async function entrega(id: string, por: "DUENO" | "HALLAZGO", rechazada: boolean) {
  const { data: c, error } = await db.from("coincidencia")
    .select("id, reporte_perdida_id, reporte_hallazgo_id").eq("id", id).single();
  if (error) throw error;
  const perdida = await reporte(c.reporte_perdida_id);
  const hallazgo = await reporte(c.reporte_hallazgo_id);
  const { data: cv } = await db.from("conversacion").select("id").eq("coincidencia_id", id).maybeSingle();
  const datos = cv ? { destino: "chat", id: cv.id } : { destino: "coincidencia", id };
  const nombre = perdida.nombre_mascota ?? "la mascota";
  const la = perdida.sexo === "MACHO" ? "lo" : "la";   // pronombre según el sexo informado
  const destinatario = por === "DUENO" ? hallazgo.usuario_id : perdida.usuario_id;
  let titulo: string;
  let cuerpo: string;
  if (rechazada) {
    titulo = por === "DUENO" ? `La familia aún no recibe a ${nombre}` : `Aún no se concreta la entrega de ${nombre}`;
    cuerpo = por === "DUENO"
      ? `Indicó que todavía no ${la} tiene. Conversen por el chat para coordinar.`
      : `Quien ${la} encontró indicó que todavía no ${la} entrega. Tu reporte sigue activo en el mapa.`;
  } else if (por === "HALLAZGO") {
    titulo = `¿Ya recibiste a ${nombre}?`;
    cuerpo = `Quien ${la} encontró marcó que te ${la} entregó. Confírmalo en el chat; si no respondes en 3 días, tu reporte se cerrará solo.`;
  } else {
    titulo = `La familia ya recibió a ${nombre}`;
    cuerpo = "Confirma la entrega en el chat para cerrar tu reporte; si no respondes en 3 días, se cerrará solo.";
  }
  return {
    enviados: await notificarUsuario(destinatario, { titulo, cuerpo, canal: "mensajes", datos, etiqueta: `entrega-${id}` }),
  };
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return new Response("Método no permitido", { status: 405 });
  const secreto = Deno.env.get("WEBHOOK_SECRET");
  if (!secreto || req.headers.get("x-webhook-secret") !== secreto) {
    return new Response("No autorizado", { status: 401 });
  }
  try {
    const evento = (await req.json()) as Evento;
    let resultado: unknown;
    switch (evento.tipo) {
      case "COINCIDENCIA": resultado = await coincidencia(evento.id); break;
      case "CONTACTO": resultado = await contacto(evento.id, evento.contacto); break;
      case "CONVERSACION": resultado = await conversacion(evento.id); break;
      case "MENSAJE": resultado = await mensaje(evento.id); break;
      case "CADUCADO": resultado = await caducado(evento.reporte_id); break;
      case "ENTREGA": resultado = await entrega(evento.id, evento.por, false); break;
      case "ENTREGA_RECHAZADA": resultado = await entrega(evento.id, evento.por, true); break;
      default: return new Response("Evento desconocido", { status: 400 });
    }
    return Response.json({ ok: true, evento: evento.tipo, resultado });
  } catch (e) {
    // Los errores de PostgREST son objetos planos: se serializan para que el registro sirva.
    const detalle = e instanceof Error ? e.message : JSON.stringify(e);
    console.error("notificar-coincidencia", detalle);
    return Response.json({ ok: false, error: detalle }, { status: 500 });
  }
});
