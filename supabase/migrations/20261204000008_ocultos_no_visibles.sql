-- Un reporte ocultado por moderación (RF-18) deja de verse para todos, salvo su autor y el rol ADMIN.
-- Antes, quien tenía una coincidencia con ese reporte lo seguía viendo (y sus fotos), porque la
-- regla de coincidencias permite revisar reportes ya cerrados, por ejemplo tras un reencuentro.
-- Detectado por la prueba de aceptación PA-35.

create or replace function public.puede_ver_reporte(p_reporte_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select public.usuario_habilitado() and exists (
    select 1 from public.reporte r
    where r.id = p_reporte_id
      and (r.estado = 'ACTIVO'
           or r.usuario_id = auth.uid()
           or public.es_admin()
           or (r.estado <> 'OCULTO' and public.reporte_en_mis_coincidencias(r.id))));
$$;


-- La política de lectura de la tabla aplica la misma regla.
drop policy reporte_lectura on public.reporte;
create policy reporte_lectura on public.reporte for select to authenticated
  using (public.usuario_habilitado() and (
         estado = 'ACTIVO' or usuario_id = (select auth.uid()) or public.es_admin()
         or (estado <> 'OCULTO' and public.reporte_en_mis_coincidencias(id))));

-- Vista que consume la aplicación (misma definición de la migración 3, con la nueva regla).
create or replace view public.reporte_visible
with (security_barrier = true)
as
select
  r.id,
  r.tipo,
  r.especie_id,  e.nombre  as especie,
  r.color_id,    co.nombre as color,
  r.tamano_id,   t.nombre  as tamano,
  r.raza_id,     ra.nombre as raza,
  r.sexo,
  r.nombre_mascota,
  r.con_responsable,
  r.fecha_evento,
  extensions.st_y(r.ubicacion_aprox::extensions.geometry) as lat_aprox,
  extensions.st_x(r.ubicacion_aprox::extensions.geometry) as lng_aprox,
  r.ubicacion_aprox as geo_aprox,
  r.estado,
  r.caduca_en,
  r.creado_en,
  r.actualizado_en,
  (r.usuario_id = auth.uid()) as es_mio,
  coalesce((select array_agg(f.ruta_storage order by f.orden) from public.foto f where f.reporte_id = r.id),
           '{}') as fotos,
  coalesce((select array_agg(re.etiqueta order by re.etiqueta) from public.reporte_etiqueta re where re.reporte_id = r.id),
           '{}') as etiquetas
from public.reporte r
join public.especie e  on e.id  = r.especie_id
join public.color   co on co.id = r.color_id
join public.tamano  t  on t.id  = r.tamano_id
left join public.raza ra on ra.id = r.raza_id
where public.usuario_habilitado()
  and (r.estado = 'ACTIVO' or r.usuario_id = auth.uid() or public.es_admin()
       or (r.estado <> 'OCULTO' and public.reporte_en_mis_coincidencias(r.id)));
