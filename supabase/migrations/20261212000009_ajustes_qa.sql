-- =============================================================================
-- EntrePatitas · Migración 9: ajustes de la prueba QA final (12-12-2026)
--
-- 1. Área de servicio: círculo de 10 km con centro en la Plaza de Armas de San Fernando.
--    El de 41 km cubría toda la comuna, hasta la cordillera.
-- 2. Entrega confirmada por ambas partes. Si quien encontró al animal lo marca como
--    devuelto (o el dueño como recuperado), se le pide confirmación a la otra parte;
--    si no responde en 3 días, el reencuentro se cierra solo. Mientras la entrega está
--    pendiente, el reporte de la otra parte sale del mapa y no genera coincidencias nuevas.
-- 3. «No es» en una coincidencia que ya no existe responde NO_DISPONIBLE (antes,
--    NO_AUTORIZADO: «No tienes permiso»).
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Área de servicio
-- -----------------------------------------------------------------------------
do $$
declare
  v_nombre text;
begin
  for v_nombre in
    select conname from pg_constraint
     where conrelid = 'public.area_servicio'::regclass and contype = 'c'
  loop
    execute format('alter table public.area_servicio drop constraint %I', v_nombre);
  end loop;
end;
$$;

update public.area_servicio
   set nombre = 'San Fernando (10 km desde la Plaza de Armas)',
       centro = extensions.st_setsrid(extensions.st_makepoint(-70.9890, -34.5855), 4326)::extensions.geography,
       radio_m = 10000
 where id = 1;

alter table public.area_servicio add constraint area_servicio_radio check (radio_m between 1000 and 50000);

-- -----------------------------------------------------------------------------
-- 2. Entrega confirmada por ambas partes
-- -----------------------------------------------------------------------------
alter table public.coincidencia
  add column entrega_dueno    timestamptz,   -- el dueño dijo que recuperó a su mascota
  add column entrega_hallazgo timestamptz;   -- quien la encontró dijo que la entregó

-- Reporte que espera la confirmación de su autor: la otra parte ya marcó la entrega.
create or replace function public.entrega_pendiente(p_reporte_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.coincidencia c
     where c.estado = 'CONFIRMADA'
       and ((c.reporte_perdida_id = p_reporte_id and c.entrega_hallazgo is not null and c.entrega_dueno is null)
         or (c.reporte_hallazgo_id = p_reporte_id and c.entrega_dueno is not null and c.entrega_hallazgo is null)));
$$;

-- Candidatos: además de lo anterior, se excluyen los reportes con una entrega pendiente.
create or replace function public.candidatos_coincidencia(
  p_tipo         text,
  p_especie_id   smallint,
  p_ubicacion    extensions.geography,
  p_creado_en    timestamptz,
  p_caduca_en    timestamptz,
  p_fecha_evento timestamptz,
  p_excluir_usuario uuid default null)
returns table (id uuid, distancia_m double precision)
language sql
stable
set search_path = ''
as $$
  select r.id, extensions.st_distance(r.ubicacion, p_ubicacion) as distancia_m
  from public.reporte r
  cross join lateral (select
    case when r.tipo = 'PERDIDA'  then r.creado_en    else p_creado_en    end as publicada,
    case when r.tipo = 'PERDIDA'  then r.caduca_en    else p_caduca_en    end as vence,
    case when r.tipo = 'HALLAZGO' then r.fecha_evento else p_fecha_evento end as visto
  ) v
  where r.estado = 'ACTIVO'
    and r.tipo <> p_tipo
    and r.especie_id = p_especie_id
    and extensions.st_dwithin(r.ubicacion, p_ubicacion, 5000)            -- radio en metros
    and v.visto between v.publicada - interval '2 days' and v.vence
    and (p_excluir_usuario is null or r.usuario_id <> p_excluir_usuario)
    and not public.entrega_pendiente(r.id);
$$;

-- El reporte nuevo tampoco busca pareja si su autor tiene una entrega pendiente con él
-- (por ejemplo, al renovarlo).
create or replace function public.trg_evaluar_coincidencias()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  if new.estado = 'ACTIVO' and not public.entrega_pendiente(new.id) then
    perform public.evaluar_coincidencias(new.id);
  end if;
  return null;
end;
$$;

-- Mapa: tampoco muestra los reportes con una entrega pendiente.
create or replace function public.buscar_reportes(
  p_lat        double precision,
  p_lng        double precision,
  p_radio_m    integer,
  p_tipo       text     default null,
  p_especie_id smallint default null,
  p_color_id   smallint default null,
  p_tamano_id  smallint default null,
  p_raza_id    smallint default null,
  p_desde      timestamptz default null)
returns setof public.reporte_visible
language sql
stable
set search_path = ''
as $$
  select v.*
  from public.reporte_visible v
  where v.estado = 'ACTIVO'
    and not public.entrega_pendiente(v.id)
    and extensions.st_dwithin(
          v.geo_aprox,
          extensions.st_setsrid(extensions.st_makepoint(p_lng, p_lat), 4326)::extensions.geography,
          least(greatest(p_radio_m, 100), 41000))
    and (p_tipo is null
         or (p_tipo = 'PERDIDA' and v.tipo = 'PERDIDA')
         or (p_tipo = 'HALLAZGO' and v.tipo = 'HALLAZGO' and v.con_responsable)
         or (p_tipo = 'AVISTAMIENTO' and v.tipo = 'HALLAZGO' and not v.con_responsable))
    and (p_especie_id is null or v.especie_id = p_especie_id)
    and (p_color_id   is null or v.color_id   = p_color_id)
    and (p_tamano_id  is null or v.tamano_id  = p_tamano_id)
    and (p_raza_id    is null or v.raza_id    = p_raza_id)
    and (p_desde      is null or v.fecha_evento >= p_desde)
  order by extensions.st_distance(
             v.geo_aprox,
             extensions.st_setsrid(extensions.st_makepoint(p_lng, p_lat), 4326)::extensions.geography)
  limit 300;
$$;

-- Registra la entrega de una parte en una coincidencia confirmada y cierra su reporte.
-- Si la otra parte ya la había marcado, cierra también el otro reporte y el chat.
-- Devuelve 'COMPLETA' o 'ESPERANDO'. Uso interno (no se expone a la aplicación).
create or replace function privado.registrar_entrega(p_coincidencia_id uuid, p_rol text)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_c public.coincidencia%rowtype;
begin
  select * into v_c from public.coincidencia where id = p_coincidencia_id for update;
  perform 1 from public.reporte
   where id in (v_c.reporte_perdida_id, v_c.reporte_hallazgo_id) order by id for update;

  if p_rol = 'DUENO' then
    update public.coincidencia set entrega_dueno = coalesce(entrega_dueno, now())
     where id = p_coincidencia_id returning * into v_c;
    update public.reporte set estado = 'REENCONTRADO'
     where id = v_c.reporte_perdida_id and estado in ('ACTIVO', 'CADUCADO');
  else
    update public.coincidencia set entrega_hallazgo = coalesce(entrega_hallazgo, now())
     where id = p_coincidencia_id returning * into v_c;
    update public.reporte set estado = 'REENCONTRADO'
     where id = v_c.reporte_hallazgo_id and estado in ('ACTIVO', 'CADUCADO');
  end if;

  if v_c.entrega_dueno is not null and v_c.entrega_hallazgo is not null then
    update public.reporte set estado = 'REENCONTRADO'
     where id in (v_c.reporte_perdida_id, v_c.reporte_hallazgo_id) and estado in ('ACTIVO', 'CADUCADO');
    update public.conversacion set cerrada_en = now()
     where coincidencia_id = p_coincidencia_id and cerrada_en is null;
    return 'COMPLETA';
  end if;

  -- Aviso a la otra parte para que confirme (webhook asíncrono).
  perform privado.enviar_webhook(jsonb_build_object('tipo', 'ENTREGA', 'id', p_coincidencia_id, 'por', p_rol));
  return 'ESPERANDO';
end;
$$;

-- Cierra las conversaciones de las coincidencias de un reporte, salvo la indicada.
create or replace function privado.cerrar_otros_chats(p_reporte_id uuid, p_salvo uuid)
returns void
language sql
security definer
set search_path = ''
as $$
  update public.conversacion cv set cerrada_en = now()
    from public.coincidencia c
   where cv.coincidencia_id = c.id and cv.cerrada_en is null
     and (c.reporte_perdida_id = p_reporte_id or c.reporte_hallazgo_id = p_reporte_id)
     and (p_salvo is null or c.id <> p_salvo);
$$;

-- marcar_reencontrado: el autor cierra su propio reporte. Si el reporte tiene una
-- coincidencia confirmada (la indicada o la única), queda registrada su entrega y se
-- le pide confirmar a la otra parte. Ya no cierra el reporte ajeno sin su confirmación.
-- Devuelve 'CERRADO', 'ESPERANDO' o 'COMPLETA' (antes no devolvía nada).
drop function public.marcar_reencontrado(uuid, uuid);
create function public.marcar_reencontrado(p_reporte_id uuid, p_coincidencia_id uuid default null)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_r      public.reporte%rowtype;
  v_c      uuid;
  v_n      integer;
  v_rol    text;
  v_result text := 'CERRADO';
begin
  if not public.usuario_habilitado() then
    raise exception 'CUENTA_NO_HABILITADA';
  end if;
  select * into v_r from public.reporte where id = p_reporte_id and usuario_id = auth.uid();
  if not found then
    raise exception 'NO_AUTORIZADO';
  end if;
  v_rol := case when v_r.tipo = 'PERDIDA' then 'DUENO' else 'HALLAZGO' end;

  if p_coincidencia_id is not null then
    select id into v_c from public.coincidencia
     where id = p_coincidencia_id and estado = 'CONFIRMADA'
       and (reporte_perdida_id = p_reporte_id or reporte_hallazgo_id = p_reporte_id);
  else
    select count(*) into v_n from public.coincidencia
     where estado = 'CONFIRMADA' and (reporte_perdida_id = p_reporte_id or reporte_hallazgo_id = p_reporte_id);
    if v_n = 1 then
      select id into v_c from public.coincidencia
       where estado = 'CONFIRMADA' and (reporte_perdida_id = p_reporte_id or reporte_hallazgo_id = p_reporte_id);
    end if;
  end if;

  if v_c is not null then
    v_result := privado.registrar_entrega(v_c, v_rol);
  else
    update public.reporte set estado = 'REENCONTRADO'
     where id = p_reporte_id and estado in ('ACTIVO', 'CADUCADO');
  end if;

  perform privado.cerrar_otros_chats(p_reporte_id, v_c);
  return v_result;
end;
$$;

-- responder_entrega: la otra parte confirma (cierra su reporte y el chat) o indica que
-- la entrega aún no ocurre (se anula el aviso y su reporte vuelve al mapa).
create or replace function public.responder_entrega(p_id uuid, p_confirma boolean)
returns text
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_c   public.coincidencia%rowtype;
  v_rol text := public.rol_en_coincidencia(p_id);
begin
  if not public.usuario_habilitado() then
    raise exception 'CUENTA_NO_HABILITADA';
  end if;
  select * into v_c from public.coincidencia where id = p_id for update;
  if not found then
    raise exception 'NO_DISPONIBLE';
  end if;
  if v_rol is null then
    raise exception 'NO_AUTORIZADO';
  end if;
  if v_c.estado <> 'CONFIRMADA'
     or (v_rol = 'DUENO' and v_c.entrega_hallazgo is null)
     or (v_rol = 'HALLAZGO' and v_c.entrega_dueno is null) then
    raise exception 'NO_DISPONIBLE' using hint = 'No hay una entrega por confirmar.';
  end if;

  if p_confirma then
    return privado.registrar_entrega(p_id, v_rol);
  end if;

  if v_rol = 'DUENO' then
    update public.coincidencia set entrega_hallazgo = null where id = p_id;
  else
    update public.coincidencia set entrega_dueno = null where id = p_id;
  end if;
  perform privado.enviar_webhook(jsonb_build_object('tipo', 'ENTREGA_RECHAZADA', 'id', p_id, 'por', v_rol));
  return 'RECHAZADA';
end;
$$;

-- Tarea programada: si la otra parte no responde en 3 días, el reencuentro se cierra solo.
create or replace function public.cerrar_entregas_vencidas()
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_c record;
  v_n integer := 0;
begin
  for v_c in
    select id, case when entrega_dueno is null then 'DUENO' else 'HALLAZGO' end as rol
      from public.coincidencia
     where estado = 'CONFIRMADA'
       and (entrega_dueno is null) <> (entrega_hallazgo is null)
       and coalesce(entrega_dueno, entrega_hallazgo) < now() - interval '3 days'
  loop
    perform privado.registrar_entrega(v_c.id, v_c.rol);
    v_n := v_n + 1;
  end loop;
  return v_n;
end;
$$;

select cron.schedule('cerrar-entregas-vencidas', '15 * * * *', $$select public.cerrar_entregas_vencidas();$$);

-- confirmar_coincidencia: no se puede confirmar con un reporte que espera una entrega.
create or replace function public.confirmar_coincidencia(p_id uuid)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_c      public.coincidencia%rowtype;
  v_conv   uuid;
  v_activos integer;
  v_resp   boolean;
begin
  if not public.usuario_habilitado() then
    raise exception 'CUENTA_NO_HABILITADA';
  end if;
  select * into v_c from public.coincidencia where id = p_id;
  if not found then
    raise exception 'NO_DISPONIBLE' using hint = 'La coincidencia ya no está disponible.';
  end if;
  if not exists (select 1 from public.reporte where id = v_c.reporte_perdida_id and usuario_id = auth.uid()) then
    raise exception 'NO_AUTORIZADO';
  end if;

  perform 1 from public.reporte
   where id in (v_c.reporte_perdida_id, v_c.reporte_hallazgo_id)
   order by id for update;
  select * into v_c from public.coincidencia where id = p_id for update;

  if v_c.estado = 'CONFIRMADA' then
    select id into v_conv from public.conversacion where coincidencia_id = p_id;
    return v_conv;
  end if;
  if v_c.estado <> 'PROPUESTA' then
    raise exception 'NO_DISPONIBLE' using hint = 'La coincidencia ya no está disponible.';
  end if;

  select count(*) into v_activos from public.reporte
   where id in (v_c.reporte_perdida_id, v_c.reporte_hallazgo_id) and estado = 'ACTIVO'
     and not public.entrega_pendiente(id);
  if v_activos < 2 then
    raise exception 'NO_DISPONIBLE' using hint = 'Uno de los reportes ya no está activo.';
  end if;

  update public.coincidencia set estado = 'CONFIRMADA', resuelta_en = now()
   where id = p_id and estado = 'PROPUESTA';

  select con_responsable into v_resp from public.reporte where id = v_c.reporte_hallazgo_id;
  if v_resp then
    insert into public.conversacion (coincidencia_id) values (p_id)
    on conflict (coincidencia_id) do nothing;
    select id into v_conv from public.conversacion where coincidencia_id = p_id;
  end if;
  return v_conv;
end;
$$;

-- -----------------------------------------------------------------------------
-- 3. «No es»: errores claros si la coincidencia ya no existe o ya se resolvió
-- -----------------------------------------------------------------------------
create or replace function public.descartar_coincidencia(p_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_c public.coincidencia%rowtype;
begin
  if not public.usuario_habilitado() then
    raise exception 'CUENTA_NO_HABILITADA';
  end if;
  select * into v_c from public.coincidencia where id = p_id for update;
  if not found then
    -- La otra parte eliminó su reporte (y con él la coincidencia) mientras se revisaba.
    raise exception 'NO_DISPONIBLE' using hint = 'La coincidencia ya no está disponible.';
  end if;
  if not exists (select 1 from public.reporte r where r.id = v_c.reporte_perdida_id and r.usuario_id = auth.uid()) then
    raise exception 'NO_AUTORIZADO';
  end if;
  if v_c.estado = 'PROPUESTA' then
    update public.coincidencia set estado = 'DESCARTADA', resuelta_en = now() where id = p_id;
  elsif v_c.estado = 'CONFIRMADA' then
    raise exception 'NO_DISPONIBLE' using hint = 'Ya confirmaste esta coincidencia.';
  end if;
  -- DESCARTADA: no hay nada que hacer (doble toque o descarte automático).
end;
$$;

-- detalle_coincidencia: NO_DISPONIBLE si ya no existe; incluye el estado de la entrega.
create or replace function public.detalle_coincidencia(p_id uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_rol text := public.rol_en_coincidencia(p_id);
  v_c   public.coincidencia%rowtype;
  v_p   public.reporte%rowtype;
  v_h   public.reporte%rowtype;
  v_k   record;
begin
  if not exists (select 1 from public.coincidencia where id = p_id) then
    raise exception 'NO_DISPONIBLE' using hint = 'La coincidencia ya no está disponible.';
  end if;
  if v_rol is null or not public.usuario_habilitado() then
    raise exception 'NO_AUTORIZADO';
  end if;
  select * into v_c from public.coincidencia where id = p_id;
  select * into v_p from public.reporte where id = v_c.reporte_perdida_id;
  select * into v_h from public.reporte where id = v_c.reporte_hallazgo_id;
  select * into v_k from public.componentes_puntaje(
    v_p.color_id, v_h.color_id, v_p.tamano_id, v_h.tamano_id,
    public.etiquetas_de(v_p.id), public.etiquetas_de(v_h.id), v_p.sexo, v_h.sexo,
    v_p.raza_id, v_h.raza_id, v_c.distancia_m);

  return jsonb_build_object(
    'id', v_c.id,
    'rol', v_rol,
    'estado', v_c.estado,
    'contacto', v_c.contacto,
    'puntaje', v_c.puntaje,
    'distancia_m', (round(v_c.distancia_m / 100.0) * 100)::integer,
    'creada_en', v_c.creada_en,
    'reporte_perdida_id', v_p.id,
    'reporte_hallazgo_id', v_h.id,
    'con_responsable', v_h.con_responsable,
    'conversacion_id', (select cv.id from public.conversacion cv where cv.coincidencia_id = v_c.id),
    'entrega_mia', case when v_rol = 'DUENO' then v_c.entrega_dueno else v_c.entrega_hallazgo end,
    'entrega_otro', case when v_rol = 'DUENO' then v_c.entrega_hallazgo else v_c.entrega_dueno end,
    'componentes', jsonb_build_object(
      'color', v_k.color, 'tamano', v_k.tamano, 'etiquetas', v_k.etiquetas,
      'sexo', v_k.sexo, 'raza', v_k.raza, 'cercania', v_k.cercania));
end;
$$;

-- -----------------------------------------------------------------------------
-- Datos de la entrega para la aplicación: listado de chats y detalle de coincidencia
-- -----------------------------------------------------------------------------
drop function public.listar_conversaciones();
create function public.listar_conversaciones()
returns table (
  id                uuid,
  coincidencia_id   uuid,
  creada_en         timestamptz,
  cerrada_en        timestamptz,
  rol               text,
  otro_nombre       text,
  nombre_mascota    text,
  especie           text,
  reporte_perdida_id  uuid,
  reporte_hallazgo_id uuid,
  foto              text,
  ultimo_mensaje    text,
  ultimo_enviado_en timestamptz,
  ultimo_es_mio     boolean,
  entrega_mia       timestamptz,
  entrega_otro      timestamptz)
language sql
stable
security definer
set search_path = ''
as $$
  select cv.id, c.id, cv.creada_en, cv.cerrada_en, x.rol,
         case when x.rol = 'DUENO' then ph.nombre_visible else pp.nombre_visible end,
         rp.nombre_mascota, e.nombre, rp.id, rh.id,
         coalesce((select f.ruta_storage from public.foto f where f.reporte_id = rp.id order by f.orden limit 1),
                  (select f.ruta_storage from public.foto f where f.reporte_id = rh.id order by f.orden limit 1)),
         m.contenido, m.enviado_en, m.emisor_id = auth.uid(),
         case when x.rol = 'DUENO' then c.entrega_dueno else c.entrega_hallazgo end,
         case when x.rol = 'DUENO' then c.entrega_hallazgo else c.entrega_dueno end
  from public.conversacion cv
  join public.coincidencia c on c.id = cv.coincidencia_id
  cross join lateral (select public.rol_en_coincidencia(c.id) as rol) x
  join public.reporte rp on rp.id = c.reporte_perdida_id
  join public.reporte rh on rh.id = c.reporte_hallazgo_id
  join public.especie e on e.id = rp.especie_id
  join public.perfil pp on pp.id = rp.usuario_id
  join public.perfil ph on ph.id = rh.usuario_id
  left join lateral (
    select mm.contenido, mm.enviado_en, mm.emisor_id from public.mensaje mm
     where mm.conversacion_id = cv.id order by mm.enviado_en desc limit 1) m on true
  where x.rol is not null and public.usuario_habilitado()
  order by coalesce(m.enviado_en, cv.creada_en) desc;
$$;

-- -----------------------------------------------------------------------------
-- Privilegios
-- -----------------------------------------------------------------------------
-- entrega_pendiente la usa buscar_reportes, que corre con los permisos del usuario.
revoke execute on function public.entrega_pendiente(uuid) from public, anon;
grant execute on function public.entrega_pendiente(uuid) to authenticated;

revoke execute on function
  public.cerrar_entregas_vencidas(),
  privado.registrar_entrega(uuid, text),
  privado.cerrar_otros_chats(uuid, uuid)
  from public, anon, authenticated;

revoke execute on function
  public.marcar_reencontrado(uuid, uuid), public.responder_entrega(uuid, boolean),
  public.listar_conversaciones(), public.descartar_coincidencia(uuid), public.confirmar_coincidencia(uuid)
  from public, anon;
grant execute on function
  public.marcar_reencontrado(uuid, uuid), public.responder_entrega(uuid, boolean),
  public.listar_conversaciones(), public.descartar_coincidencia(uuid), public.confirmar_coincidencia(uuid)
  to authenticated;
