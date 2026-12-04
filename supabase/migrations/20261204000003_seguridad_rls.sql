-- =============================================================================
-- EntrePatitas · Migración 3: funciones de seguridad, vista pública y políticas RLS
-- Informe 2: «Seguridad y Privacidad», Tabla 24 (políticas RLS por tabla) y
-- «Protección de la ubicación y de los datos personales».
-- =============================================================================

-- -----------------------------------------------------------------------------
-- Funciones auxiliares (SECURITY DEFINER: se usan dentro de las políticas sin
-- recursión de RLS). Todas fijan search_path vacío.
-- -----------------------------------------------------------------------------

-- Sesión iniciada y cuenta no suspendida (suspendido_hasta nulo o vencido).
create or replace function public.usuario_habilitado()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.perfil p
    where p.id = auth.uid()
      and (p.suspendido_hasta is null or p.suspendido_hasta <= now()));
$$;

create or replace function public.es_admin()
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.perfil p
    where p.id = auth.uid() and p.rol = 'ADMIN'
      and (p.suspendido_hasta is null or p.suspendido_hasta <= now()));
$$;

-- Rol del usuario actual en una coincidencia:
--   'DUENO'    autor del reporte de pérdida;
--   'HALLAZGO' autor del hallazgo, solo si se hizo responsable o recibió una solicitud de contacto;
--   NULL       no participa (o no debe verla aún).
create or replace function public.rol_en_coincidencia(p_coincidencia_id uuid)
returns text
language sql
stable
security definer
set search_path = ''
as $$
  select case
    when rp.usuario_id = auth.uid() then 'DUENO'
    when rh.usuario_id = auth.uid() and (rh.con_responsable or c.contacto is not null) then 'HALLAZGO'
  end
  from public.coincidencia c
  join public.reporte rp on rp.id = c.reporte_perdida_id
  join public.reporte rh on rh.id = c.reporte_hallazgo_id
  where c.id = p_coincidencia_id;
$$;

-- El reporte participa en alguna coincidencia visible para el usuario actual.
create or replace function public.reporte_en_mis_coincidencias(p_reporte_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.coincidencia c
    where (c.reporte_perdida_id = p_reporte_id or c.reporte_hallazgo_id = p_reporte_id)
      and public.rol_en_coincidencia(c.id) is not null);
$$;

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
           or public.reporte_en_mis_coincidencias(r.id)));
$$;

create or replace function public.es_participante(p_conversacion_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.conversacion cv
    where cv.id = p_conversacion_id
      and public.rol_en_coincidencia(cv.coincidencia_id) is not null);
$$;

create or replace function public.es_autor_reporte(p_reporte_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (select 1 from public.reporte r where r.id = p_reporte_id and r.usuario_id = auth.uid());
$$;

-- -----------------------------------------------------------------------------
-- Privilegios: la API solo expone lo necesario. El rol anon no accede a nada.
-- -----------------------------------------------------------------------------
revoke all on all tables    in schema public from anon, authenticated;
revoke all on all sequences in schema public from anon, authenticated;
alter default privileges in schema public revoke all on tables    from anon;
alter default privileges in schema public revoke all on sequences from anon;
alter default privileges in schema public revoke all on functions from anon, public;

-- Catálogos: lectura para usuarios autenticados; los cambios se hacen con migraciones.
grant select on public.especie, public.color, public.tamano, public.raza,
                public.sinonimo, public.area_servicio to authenticated;

-- perfil: lectura del nombre visible; cada usuario edita solo su nombre (nunca el rol).
grant select (id, nombre_visible, creado_en) on public.perfil to authenticated;
grant update (nombre_visible)                on public.perfil to authenticated;

-- reporte: la columna ubicacion (punto exacto) y el autor no se entregan a otros usuarios.
grant select (id, tipo, especie_id, color_id, tamano_id, raza_id, sexo, nombre_mascota,
              con_responsable, fecha_evento, ubicacion_aprox, estado, caduca_en,
              creado_en, actualizado_en) on public.reporte to authenticated;
grant insert (id, usuario_id, tipo, especie_id, color_id, tamano_id, raza_id, sexo,
              nombre_mascota, con_responsable, fecha_evento, ubicacion) on public.reporte to authenticated;
grant update (especie_id, color_id, tamano_id, raza_id, sexo, nombre_mascota,
              con_responsable, fecha_evento, ubicacion) on public.reporte to authenticated;
grant delete on public.reporte to authenticated;
alter table public.reporte alter column usuario_id set default auth.uid();

grant select, insert, delete on public.foto             to authenticated;
grant select, insert, delete on public.reporte_etiqueta to authenticated;
grant select                 on public.coincidencia     to authenticated;
grant select                 on public.conversacion     to authenticated;
grant select                 on public.mensaje          to authenticated;
grant insert (conversacion_id, emisor_id, contenido) on public.mensaje to authenticated;
alter table public.mensaje alter column emisor_id set default auth.uid();
grant select                 on public.denuncia         to authenticated;
grant insert (reporte_id, denunciante_id, motivo, detalle) on public.denuncia to authenticated;
alter table public.denuncia alter column denunciante_id set default auth.uid();
grant select, insert, update, delete on public.dispositivo to authenticated;

-- -----------------------------------------------------------------------------
-- Políticas RLS (Tabla 24). Todas exigen sesión y cuenta no suspendida.
-- -----------------------------------------------------------------------------
alter table public.especie          enable row level security;
alter table public.color            enable row level security;
alter table public.tamano           enable row level security;
alter table public.raza             enable row level security;
alter table public.sinonimo         enable row level security;
alter table public.area_servicio    enable row level security;
alter table public.perfil           enable row level security;
alter table public.reporte          enable row level security;
alter table public.foto             enable row level security;
alter table public.reporte_etiqueta enable row level security;
alter table public.coincidencia     enable row level security;
alter table public.conversacion     enable row level security;
alter table public.mensaje          enable row level security;
alter table public.denuncia         enable row level security;
alter table public.dispositivo      enable row level security;

-- Catálogos y sinónimos: lectura para usuarios autenticados.
create policy catalogo_lectura on public.especie       for select to authenticated using (true);
create policy catalogo_lectura on public.color         for select to authenticated using (true);
create policy catalogo_lectura on public.tamano        for select to authenticated using (true);
create policy catalogo_lectura on public.raza          for select to authenticated using (true);
create policy catalogo_lectura on public.sinonimo      for select to authenticated using (true);
create policy catalogo_lectura on public.area_servicio for select to authenticated using (true);

-- perfil
create policy perfil_lectura on public.perfil for select to authenticated
  using (public.usuario_habilitado() or id = (select auth.uid()));
create policy perfil_edicion on public.perfil for update to authenticated
  using (id = (select auth.uid())) with check (id = (select auth.uid()));

-- reporte: activos de cualquier usuario, los propios en cualquier estado y, para el
-- rol ADMIN, todos. También los que participan en una coincidencia del usuario.
create policy reporte_lectura on public.reporte for select to authenticated
  using (public.usuario_habilitado() and (
         estado = 'ACTIVO' or usuario_id = (select auth.uid()) or public.es_admin()
         or public.reporte_en_mis_coincidencias(id)));
create policy reporte_insercion on public.reporte for insert to authenticated
  with check (usuario_id = (select auth.uid()) and public.usuario_habilitado());
create policy reporte_edicion on public.reporte for update to authenticated
  using (usuario_id = (select auth.uid()) and public.usuario_habilitado())
  with check (usuario_id = (select auth.uid()));
create policy reporte_eliminacion on public.reporte for delete to authenticated
  using (usuario_id = (select auth.uid()));

-- foto y etiquetas: se leen si se puede ver el reporte; solo el autor las crea o borra.
create policy foto_lectura on public.foto for select to authenticated
  using (public.puede_ver_reporte(reporte_id));
create policy foto_insercion on public.foto for insert to authenticated
  with check (public.es_autor_reporte(reporte_id) and public.usuario_habilitado()
              and split_part(ruta_storage, '/', 1) = (select auth.uid())::text
              and split_part(ruta_storage, '/', 2) = reporte_id::text);
create policy foto_eliminacion on public.foto for delete to authenticated
  using (public.es_autor_reporte(reporte_id));

create policy etiqueta_lectura on public.reporte_etiqueta for select to authenticated
  using (public.puede_ver_reporte(reporte_id));
create policy etiqueta_insercion on public.reporte_etiqueta for insert to authenticated
  with check (public.es_autor_reporte(reporte_id) and public.usuario_habilitado());
create policy etiqueta_eliminacion on public.reporte_etiqueta for delete to authenticated
  using (public.es_autor_reporte(reporte_id));

-- coincidencia: el autor de la pérdida; el autor del hallazgo solo si se hizo
-- responsable o si recibió una solicitud de contacto. Los cambios, solo por RPC.
create policy coincidencia_lectura on public.coincidencia for select to authenticated
  using (public.usuario_habilitado() and public.rol_en_coincidencia(id) is not null);

-- conversacion y mensaje: solo los dos participantes; en mensaje, emisor_id = auth.uid().
create policy conversacion_lectura on public.conversacion for select to authenticated
  using (public.usuario_habilitado() and public.es_participante(id));
create policy mensaje_lectura on public.mensaje for select to authenticated
  using (public.usuario_habilitado() and public.es_participante(conversacion_id));
create policy mensaje_envio on public.mensaje for insert to authenticated
  with check (emisor_id = (select auth.uid())
              and public.usuario_habilitado()
              and public.es_participante(conversacion_id)
              and exists (select 1 from public.conversacion cv
                          where cv.id = conversacion_id and cv.cerrada_en is null));

-- denuncia: el denunciante ve sus denuncias y el rol ADMIN todas.
create policy denuncia_lectura on public.denuncia for select to authenticated
  using (denunciante_id = (select auth.uid()) or public.es_admin());
create policy denuncia_creacion on public.denuncia for insert to authenticated
  with check (denunciante_id = (select auth.uid())
              and public.usuario_habilitado()
              and public.puede_ver_reporte(reporte_id)
              and not public.es_autor_reporte(reporte_id));

-- dispositivo: solo los tokens propios.
create policy dispositivo_propio on public.dispositivo for all to authenticated
  using (usuario_id = (select auth.uid())) with check (usuario_id = (select auth.uid()));

-- -----------------------------------------------------------------------------
-- Vista que consume la aplicación: solo expone la ubicación aproximada.
-- Se ejecuta con los privilegios de su dueño y replica la regla de lectura de RLS.
-- -----------------------------------------------------------------------------
create view public.reporte_visible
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
       or public.reporte_en_mis_coincidencias(r.id));

revoke all on public.reporte_visible from anon, public;
grant select on public.reporte_visible to authenticated;

-- Las funciones auxiliares no se exponen como RPC a anon.
revoke execute on function public.usuario_habilitado(), public.es_admin(),
  public.rol_en_coincidencia(uuid), public.reporte_en_mis_coincidencias(uuid),
  public.puede_ver_reporte(uuid), public.es_participante(uuid), public.es_autor_reporte(uuid),
  public.crear_perfil(), public.validar_reporte(), public.limpiar_texto(text)
  from public, anon;
grant execute on function public.usuario_habilitado(), public.es_admin(),
  public.rol_en_coincidencia(uuid), public.reporte_en_mis_coincidencias(uuid),
  public.puede_ver_reporte(uuid), public.es_participante(uuid), public.es_autor_reporte(uuid),
  public.limpiar_texto(text)
  to authenticated;
