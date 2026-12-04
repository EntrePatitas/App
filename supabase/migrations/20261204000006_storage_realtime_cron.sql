-- =============================================================================
-- EntrePatitas · Migración 6: almacenamiento de fotos, tiempo real y caducidad
-- Informe 2: Tabla 24 (foto y bucket), «Supabase Realtime» y pg_cron (Tabla 23).
-- =============================================================================

-- -----------------------------------------------------------------------------
-- Bucket privado de fotografías: {usuario_id}/{reporte_id}/{orden}.jpg
-- -----------------------------------------------------------------------------
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('fotos', 'fotos', false, 5242880, array['image/jpeg'])
on conflict (id) do update
  set public = false, file_size_limit = 5242880, allowed_mime_types = array['image/jpeg'];

-- Puede ver una foto quien puede ver su reporte, y el autor sus propias cargas.
create or replace function public.puede_ver_foto(p_ruta text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select public.usuario_habilitado() and (
    split_part(p_ruta, '/', 1) = auth.uid()::text
    or exists (select 1 from public.foto f
               where f.ruta_storage = p_ruta and public.puede_ver_reporte(f.reporte_id)));
$$;

revoke execute on function public.puede_ver_foto(text) from public, anon;
grant  execute on function public.puede_ver_foto(text) to authenticated;

create policy fotos_lectura on storage.objects for select to authenticated
  using (bucket_id = 'fotos' and public.puede_ver_foto(name));

-- La primera carpeta de la ruta debe ser auth.uid().
create policy fotos_carga on storage.objects for insert to authenticated
  with check (bucket_id = 'fotos'
              and (storage.foldername(name))[1] = (select auth.uid())::text
              and public.usuario_habilitado());

create policy fotos_eliminacion on storage.objects for delete to authenticated
  using (bucket_id = 'fotos' and (storage.foldername(name))[1] = (select auth.uid())::text);

-- -----------------------------------------------------------------------------
-- Supabase Realtime: mensajes del chat y cambios de coincidencias y conversaciones.
-- Las políticas RLS de cada tabla filtran lo que recibe cada suscriptor.
-- -----------------------------------------------------------------------------
alter publication supabase_realtime add table public.mensaje, public.coincidencia, public.conversacion;

-- -----------------------------------------------------------------------------
-- Tarea programada diaria (04:00 de Chile continental en horario de verano = 07:00 UTC).
-- -----------------------------------------------------------------------------
select cron.schedule('caducar-reportes', '0 7 * * *', $$select public.caducar_reportes();$$);
