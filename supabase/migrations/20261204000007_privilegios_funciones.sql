-- Privilegios mínimos del rol service_role, que usan solo las Edge Functions del servidor.
-- El proyecto no concede DML por defecto a service_role sobre tablas nuevas, así que se
-- otorga exactamente lo que necesita notificar-coincidencia (Informe 2, Tabla 23):
-- leer los reportes y la conversación, marcar notificada_en una sola vez y borrar
-- tokens FCM que Firebase informa como no registrados.

grant select                 on public.reporte      to service_role;
grant select, update         on public.coincidencia to service_role;
grant select                 on public.conversacion to service_role;
grant select                 on public.mensaje      to service_role;
grant select, delete         on public.dispositivo  to service_role;
