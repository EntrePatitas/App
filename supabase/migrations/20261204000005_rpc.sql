-- =============================================================================
-- EntrePatitas · Migración 5: funciones remotas (RPC)
-- Informe 2: Tabla 23 (RPC, triggers, tareas programadas y Edge Functions) y
-- Tabla 22 (condiciones de carrera del match y su control).
-- Las RPC que cambian estados validan quién las invoca y bloquean los reportes
-- involucrados con SELECT … FOR UPDATE, siempre en orden de id.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- Cuenta
-- -----------------------------------------------------------------------------

-- Estado de la cuenta propia. Funciona incluso con la cuenta suspendida, para
-- mostrar el aviso con la fecha de término.
create or replace function public.estado_cuenta()
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
  select jsonb_build_object(
    'id', p.id,
    'nombre_visible', p.nombre_visible,
    'rol', p.rol,
    'suspendido_hasta', p.suspendido_hasta,
    'suspendido', coalesce(p.suspendido_hasta > now(), false),
    'creado_en', p.creado_en)
  from public.perfil p
  where p.id = auth.uid();
$$;

create or replace function public.registrar_dispositivo(p_token text)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if auth.uid() is null or coalesce(btrim(p_token), '') = '' then
    raise exception 'NO_AUTORIZADO';
  end if;
  -- Un token pertenece a un solo usuario: si el teléfono cambió de cuenta, se reasigna.
  delete from public.dispositivo where token_fcm = p_token;
  insert into public.dispositivo (usuario_id, token_fcm) values (auth.uid(), p_token);
end;
$$;

create or replace function public.quitar_dispositivo(p_token text)
returns void
language sql
security definer
set search_path = ''
as $$
  delete from public.dispositivo where token_fcm = p_token and usuario_id = auth.uid();
$$;

-- -----------------------------------------------------------------------------
-- Normalización (normalizar_termino, Tabla 23)
-- -----------------------------------------------------------------------------
create or replace function public.normalizar_termino(p_texto text, p_categoria text)
returns smallint
language plpgsql
stable
set search_path = ''
as $$
declare
  v_limpio text := public.limpiar_texto(p_texto);
  v_ids    smallint[];
  v_sin_matiz text;
begin
  if v_limpio is null then return null; end if;

  -- 1) Frase completa.
  select array_agg(distinct coalesce(especie_id, color_id, tamano_id, raza_id)) into v_ids
  from public.sinonimo where categoria = upper(p_categoria) and termino = v_limpio;

  -- 2) Palabras clave, omitiendo matices como «claro» y «oscuro».
  if v_ids is null then
    v_sin_matiz := btrim(regexp_replace(' ' || v_limpio || ' ',
                   ' (claro|clara|oscuro|oscura|de|del|color|tono|muy|medio) ', ' ', 'g'));
    select array_agg(distinct coalesce(s.especie_id, s.color_id, s.tamano_id, s.raza_id)) into v_ids
    from public.sinonimo s
    where s.categoria = upper(p_categoria)
      and (s.termino = v_sin_matiz
           or s.termino = any (string_to_array(v_sin_matiz, ' ')));
  end if;

  -- 3) Sin equivalencia o más de un resultado: no se decide automáticamente.
  if v_ids is null or array_length(v_ids, 1) <> 1 then
    return null;
  end if;
  return v_ids[1];
end;
$$;

-- Interpreta el texto del buscador: reconoce especie, color, tamaño y raza.
-- Devuelve los valores del catálogo y las palabras que no reconoció.
create or replace function public.interpretar_busqueda(p_texto text)
returns jsonb
language plpgsql
stable
set search_path = ''
as $$
declare
  v_palabras text[] := string_to_array(public.limpiar_texto(p_texto), ' ');
  v_n        integer := coalesce(array_length(v_palabras, 1), 0);
  v_i        integer := 1;
  v_largo    integer;
  v_frase    text;
  v_fila     record;
  v_encontro boolean;
  v_res      jsonb := '{}'::jsonb;
  v_no_rec   text[] := '{}';
  v_omitir   text[] := array['de','del','la','el','los','las','un','una','y','con','en','color','tono',
                             'claro','clara','oscuro','oscura','muy','perdido','perdida','encontrado',
                             'encontrada','visto','vista','mi','su'];
begin
  while v_i <= v_n loop
    v_encontro := false;
    -- Busca primero la frase más larga (hasta 3 palabras) y luego palabras sueltas.
    for v_largo in reverse least(3, v_n - v_i + 1) .. 1 loop
      v_frase := array_to_string(v_palabras[v_i : v_i + v_largo - 1], ' ');
      for v_fila in
        select categoria, coalesce(especie_id, color_id, tamano_id, raza_id) as valor
        from public.sinonimo where termino = v_frase
      loop
        v_encontro := true;
        if v_res ? lower(v_fila.categoria) and (v_res ->> lower(v_fila.categoria))::int <> v_fila.valor then
          v_res := v_res || jsonb_build_object('ambiguo', true);
        else
          v_res := v_res || jsonb_build_object(lower(v_fila.categoria), v_fila.valor);
        end if;
      end loop;
      if v_encontro then
        v_i := v_i + v_largo;
        exit;
      end if;
    end loop;
    if not v_encontro then
      if not (v_palabras[v_i] = any (v_omitir)) then
        v_no_rec := v_no_rec || v_palabras[v_i];
      end if;
      v_i := v_i + 1;
    end if;
  end loop;
  return v_res || jsonb_build_object('no_reconocidos', to_jsonb(v_no_rec));
end;
$$;

-- -----------------------------------------------------------------------------
-- Búsqueda y exploración (RF-11, RF-12): solo reportes activos dentro del radio.
-- El filtro usa la zona aproximada; la distancia exacta nunca sale de la base.
-- -----------------------------------------------------------------------------
create or replace function public.buscar_reportes(
  p_lat        double precision,
  p_lng        double precision,
  p_radio_m    integer,
  p_tipo       text     default null,   -- 'PERDIDA', 'HALLAZGO', 'AVISTAMIENTO' o null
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

-- Punto exacto del propio reporte, para editar el pin. Nunca se entrega a otros.
create or replace function public.mi_ubicacion_exacta(p_reporte_id uuid)
returns jsonb
language sql
stable
security definer
set search_path = ''
as $$
  select jsonb_build_object(
    'lat', extensions.st_y(r.ubicacion::extensions.geometry),
    'lng', extensions.st_x(r.ubicacion::extensions.geometry))
  from public.reporte r
  where r.id = p_reporte_id and r.usuario_id = auth.uid();
$$;

-- -----------------------------------------------------------------------------
-- Publicación y edición de reportes (RF-04, RF-05, RF-06, RF-08)
-- Se ejecutan con los privilegios del usuario: aplican las políticas RLS.
-- -----------------------------------------------------------------------------
create or replace function public.publicar_reporte(
  p_id              uuid,
  p_tipo            text,
  p_especie_id      smallint,
  p_color_id        smallint,
  p_tamano_id       smallint,
  p_raza_id         smallint,
  p_sexo            text,
  p_nombre_mascota  text,
  p_con_responsable boolean,
  p_fecha_evento    timestamptz,
  p_lat             double precision,
  p_lng             double precision,
  p_fotos           text[],
  p_etiquetas       jsonb default '[]'::jsonb)   -- [{ "etiqueta": "...", "origen": "MLKIT" | "PALETTE" }]
returns uuid
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_n_fotos integer := coalesce(array_length(p_fotos, 1), 0);
  v_i       integer;
  v_et      jsonb;
begin
  if not public.usuario_habilitado() then
    raise exception 'CUENTA_NO_HABILITADA';
  end if;
  if p_especie_id is null or p_color_id is null or p_tamano_id is null or p_fecha_evento is null then
    raise exception 'DATOS_OBLIGATORIOS' using hint = 'Especie, color, tamaño y fecha son obligatorios.';
  end if;
  if v_n_fotos > 3 then
    raise exception 'DEMASIADAS_FOTOS' using hint = 'Máximo 3 fotos por reporte.';
  end if;
  if p_tipo = 'HALLAZGO' and v_n_fotos = 0 then
    raise exception 'FOTO_OBLIGATORIA' using hint = 'Un hallazgo o avistamiento necesita al menos una foto.';
  end if;

  insert into public.reporte (id, usuario_id, tipo, especie_id, color_id, tamano_id, raza_id, sexo,
                              nombre_mascota, con_responsable, fecha_evento, ubicacion)
  values (p_id, auth.uid(), p_tipo, p_especie_id, p_color_id, p_tamano_id, p_raza_id,
          coalesce(p_sexo, 'DESCONOCIDO'),
          case when p_tipo = 'PERDIDA' then nullif(btrim(p_nombre_mascota), '') end,
          case when p_tipo = 'HALLAZGO' then coalesce(p_con_responsable, false) end,
          p_fecha_evento,
          extensions.st_setsrid(extensions.st_makepoint(p_lng, p_lat), 4326)::extensions.geography);

  for v_i in 1 .. v_n_fotos loop
    insert into public.foto (reporte_id, ruta_storage, orden) values (p_id, p_fotos[v_i], v_i);
  end loop;

  for v_et in select * from jsonb_array_elements(coalesce(p_etiquetas, '[]'::jsonb)) loop
    insert into public.reporte_etiqueta (reporte_id, etiqueta, origen)
    values (p_id, public.limpiar_texto(v_et ->> 'etiqueta'), v_et ->> 'origen')
    on conflict do nothing;
  end loop;

  -- La evaluación de coincidencias corre en el trigger diferido al confirmar.
  return p_id;
end;
$$;

create or replace function public.editar_reporte(
  p_id              uuid,
  p_especie_id      smallint,
  p_color_id        smallint,
  p_tamano_id       smallint,
  p_raza_id         smallint,
  p_sexo            text,
  p_nombre_mascota  text,
  p_con_responsable boolean,
  p_fecha_evento    timestamptz,
  p_lat             double precision,
  p_lng             double precision)
returns void
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_tipo   text;
  v_estado text;
begin
  select tipo, estado into v_tipo, v_estado from public.reporte where id = p_id;
  if not found then
    raise exception 'NO_ENCONTRADO';
  end if;
  if v_estado not in ('ACTIVO', 'CADUCADO') then
    raise exception 'NO_EDITABLE' using hint = 'Un reporte cerrado u oculto no se puede editar.';
  end if;

  update public.reporte set
    especie_id      = p_especie_id,
    color_id        = p_color_id,
    tamano_id       = p_tamano_id,
    raza_id         = p_raza_id,
    sexo            = coalesce(p_sexo, 'DESCONOCIDO'),
    nombre_mascota  = case when v_tipo = 'PERDIDA' then nullif(btrim(p_nombre_mascota), '') end,
    con_responsable = case when v_tipo = 'HALLAZGO' then coalesce(p_con_responsable, false) end,
    fecha_evento    = p_fecha_evento
  where id = p_id;   -- RLS: solo el autor

  if not found then
    raise exception 'NO_AUTORIZADO';
  end if;

  -- El punto exacto solo se reemplaza si se envió uno nuevo (la columna no es legible).
  if p_lat is not null and p_lng is not null then
    update public.reporte
       set ubicacion = extensions.st_setsrid(extensions.st_makepoint(p_lng, p_lat), 4326)::extensions.geography
     where id = p_id;
  end if;
end;
$$;

-- -----------------------------------------------------------------------------
-- previsualizar_coincidencias (RF-13): no guarda datos; aplica filtros y puntaje.
-- -----------------------------------------------------------------------------
create or replace function public.previsualizar_coincidencias(
  p_especie_id   smallint,
  p_color_id     smallint,
  p_tamano_id    smallint,
  p_raza_id      smallint,
  p_sexo         text,
  p_fecha_evento timestamptz,
  p_lat          double precision,
  p_lng          double precision,
  p_etiquetas    text[] default '{}')
returns table (reporte_id uuid, puntaje numeric, distancia_m integer)
language plpgsql
stable
security definer
set search_path = ''
as $$
declare
  v_punto extensions.geography :=
    extensions.st_setsrid(extensions.st_makepoint(p_lng, p_lat), 4326)::extensions.geography;
  v_etiq text[];
begin
  if not public.usuario_habilitado() then
    raise exception 'CUENTA_NO_HABILITADA';
  end if;
  select coalesce(array_agg(distinct public.limpiar_texto(e)), '{}') into v_etiq
  from unnest(coalesce(p_etiquetas, '{}')) e where public.limpiar_texto(e) is not null;

  return query
  select x.id, x.p, x.d
  from (
    select c.id,
           public.calcular_puntaje(p_color_id, r.color_id, p_tamano_id, r.tamano_id,
                                   v_etiq, public.etiquetas_de(r.id), coalesce(p_sexo, 'DESCONOCIDO'), r.sexo,
                                   p_raza_id, r.raza_id, c.distancia_m) as p,
           -- Distancia redondeada a 100 m: no revela el punto exacto de la pérdida.
           (round(c.distancia_m / 100.0) * 100)::integer as d
    from public.candidatos_coincidencia('HALLAZGO', p_especie_id, v_punto, now(), now() + interval '30 days',
                                        p_fecha_evento, auth.uid()) c
    join public.reporte r on r.id = c.id
  ) x
  where x.p >= 70
  order by x.p desc, x.d
  limit 10;
end;
$$;

-- -----------------------------------------------------------------------------
-- Coincidencias: listado y detalle para el usuario actual
-- -----------------------------------------------------------------------------
create or replace function public.listar_coincidencias()
returns table (
  id               uuid,
  rol              text,
  estado           text,
  contacto         text,
  puntaje          numeric,
  distancia_m      integer,
  creada_en        timestamptz,
  resuelta_en      timestamptz,
  conversacion_id  uuid,
  mi_reporte_id    uuid,
  otro_reporte_id  uuid,
  con_responsable  boolean,
  nombre_mascota   text)
language sql
stable
security definer
set search_path = ''
as $$
  select c.id, x.rol, c.estado, c.contacto, c.puntaje,
         (round(c.distancia_m / 100.0) * 100)::integer,
         c.creada_en, c.resuelta_en, cv.id,
         case when x.rol = 'DUENO' then c.reporte_perdida_id else c.reporte_hallazgo_id end,
         case when x.rol = 'DUENO' then c.reporte_hallazgo_id else c.reporte_perdida_id end,
         rh.con_responsable, rp.nombre_mascota
  from public.coincidencia c
  cross join lateral (select public.rol_en_coincidencia(c.id) as rol) x
  join public.reporte rp on rp.id = c.reporte_perdida_id
  join public.reporte rh on rh.id = c.reporte_hallazgo_id
  left join public.conversacion cv on cv.coincidencia_id = c.id
  where x.rol is not null and public.usuario_habilitado()
  order by (c.estado = 'PROPUESTA') desc, c.creada_en desc;
$$;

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
    'componentes', jsonb_build_object(
      'color', v_k.color, 'tamano', v_k.tamano, 'etiquetas', v_k.etiquetas,
      'sexo', v_k.sexo, 'raza', v_k.raza, 'cercania', v_k.cercania));
end;
$$;

-- -----------------------------------------------------------------------------
-- confirmar_coincidencia (RF-19, CU-09): solo el autor de la pérdida; idempotente;
-- bloquea ambos reportes; crea la conversación si el hallazgo tiene responsable.
-- -----------------------------------------------------------------------------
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
    raise exception 'NO_ENCONTRADA';
  end if;
  if not exists (select 1 from public.reporte where id = v_c.reporte_perdida_id and usuario_id = auth.uid()) then
    raise exception 'NO_AUTORIZADO';
  end if;

  -- Bloqueo de ambos reportes en orden de id (evita interbloqueos) y de la coincidencia.
  perform 1 from public.reporte
   where id in (v_c.reporte_perdida_id, v_c.reporte_hallazgo_id)
   order by id for update;
  select * into v_c from public.coincidencia where id = p_id for update;

  -- Doble toque o dos dispositivos: devuelve el resultado de la primera confirmación.
  if v_c.estado = 'CONFIRMADA' then
    select id into v_conv from public.conversacion where coincidencia_id = p_id;
    return v_conv;
  end if;
  if v_c.estado <> 'PROPUESTA' then
    raise exception 'NO_DISPONIBLE' using hint = 'La coincidencia ya no está disponible.';
  end if;

  select count(*) into v_activos from public.reporte
   where id in (v_c.reporte_perdida_id, v_c.reporte_hallazgo_id) and estado = 'ACTIVO';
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

create or replace function public.descartar_coincidencia(p_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $$
begin
  if not public.usuario_habilitado() then
    raise exception 'CUENTA_NO_HABILITADA';
  end if;
  update public.coincidencia c set estado = 'DESCARTADA', resuelta_en = now()
   where c.id = p_id and c.estado = 'PROPUESTA'
     and exists (select 1 from public.reporte r where r.id = c.reporte_perdida_id and r.usuario_id = auth.uid());
  if not found and not exists (
      select 1 from public.coincidencia c join public.reporte r on r.id = c.reporte_perdida_id
      where c.id = p_id and r.usuario_id = auth.uid()) then
    raise exception 'NO_AUTORIZADO';
  end if;
end;
$$;

-- solicitar_contacto (CU-18): solo el autor de la pérdida, en avistamientos confirmados.
create or replace function public.solicitar_contacto(p_id uuid)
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
  select c.* into v_c from public.coincidencia c
    join public.reporte rp on rp.id = c.reporte_perdida_id
   where c.id = p_id and rp.usuario_id = auth.uid()
   for update of c;
  if not found then
    raise exception 'NO_AUTORIZADO';
  end if;
  if v_c.estado <> 'CONFIRMADA'
     or (select con_responsable from public.reporte where id = v_c.reporte_hallazgo_id) then
    raise exception 'NO_DISPONIBLE';
  end if;
  if v_c.contacto is null then
    update public.coincidencia set contacto = 'SOLICITADO' where id = p_id and contacto is null;
  end if;
end;
$$;

-- responder_contacto (CU-19): solo quien reportó el avistamiento; si acepta, crea la conversación.
create or replace function public.responder_contacto(p_id uuid, p_acepta boolean)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_c    public.coincidencia%rowtype;
  v_conv uuid;
begin
  if not public.usuario_habilitado() then
    raise exception 'CUENTA_NO_HABILITADA';
  end if;
  select c.* into v_c from public.coincidencia c
    join public.reporte rh on rh.id = c.reporte_hallazgo_id
   where c.id = p_id and rh.usuario_id = auth.uid();
  if not found then
    raise exception 'NO_AUTORIZADO';
  end if;

  -- Solo si sigue confirmada y con la solicitud pendiente (el dueño pudo descartarla).
  update public.coincidencia
     set contacto = case when p_acepta then 'ACEPTADO' else 'RECHAZADO' end
   where id = p_id and estado = 'CONFIRMADA' and contacto = 'SOLICITADO';
  if not found then
    if v_c.contacto = 'ACEPTADO' then
      select id into v_conv from public.conversacion where coincidencia_id = p_id;
      return v_conv;
    end if;
    raise exception 'NO_DISPONIBLE';
  end if;

  if p_acepta then
    insert into public.conversacion (coincidencia_id) values (p_id)
    on conflict (coincidencia_id) do nothing;
    select id into v_conv from public.conversacion where coincidencia_id = p_id;
  end if;
  return v_conv;
end;
$$;

-- -----------------------------------------------------------------------------
-- Ciclo de vida del reporte (RF-09)
-- -----------------------------------------------------------------------------

-- marcar_reencontrado: cierra el reporte y, si el dueño lo indica desde una
-- coincidencia confirmada (o tiene solo una), también el reporte de la otra parte;
-- cierra la conversación y descarta las demás coincidencias.
create or replace function public.marcar_reencontrado(p_reporte_id uuid, p_coincidencia_id uuid default null)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_r       public.reporte%rowtype;
  v_c       public.coincidencia%rowtype;
  v_ids     uuid[];
  v_n_conf  integer;
begin
  if not public.usuario_habilitado() then
    raise exception 'CUENTA_NO_HABILITADA';
  end if;
  select * into v_r from public.reporte where id = p_reporte_id and usuario_id = auth.uid();
  if not found then
    raise exception 'NO_AUTORIZADO';
  end if;

  -- Coincidencia confirmada que se cierra junto al reporte (solo si es el dueño).
  if v_r.tipo = 'PERDIDA' then
    if p_coincidencia_id is not null then
      select * into v_c from public.coincidencia
       where id = p_coincidencia_id and reporte_perdida_id = p_reporte_id and estado = 'CONFIRMADA';
    else
      select count(*) into v_n_conf from public.coincidencia
       where reporte_perdida_id = p_reporte_id and estado = 'CONFIRMADA';
      if v_n_conf = 1 then
        select * into v_c from public.coincidencia
         where reporte_perdida_id = p_reporte_id and estado = 'CONFIRMADA';
      end if;
    end if;
  end if;

  v_ids := array_remove(array[p_reporte_id, v_c.reporte_hallazgo_id], null);
  perform 1 from public.reporte where id = any (v_ids) order by id for update;

  update public.reporte set estado = 'REENCONTRADO'
   where id = any (v_ids) and estado in ('ACTIVO', 'CADUCADO');

  -- Cierra las conversaciones de las coincidencias de los reportes cerrados.
  update public.conversacion cv set cerrada_en = now()
    from public.coincidencia c
   where cv.coincidencia_id = c.id and cv.cerrada_en is null
     and (c.reporte_perdida_id = any (v_ids) or c.reporte_hallazgo_id = any (v_ids));
end;
$$;

-- renovar_reporte: solo el autor; ACTIVO y caduca_en = now() + 30 días.
-- Al renovarse se vuelven a evaluar las coincidencias (trigger diferido).
create or replace function public.renovar_reporte(p_reporte_id uuid)
returns timestamptz
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_caduca timestamptz;
begin
  if not public.usuario_habilitado() then
    raise exception 'CUENTA_NO_HABILITADA';
  end if;
  perform 1 from public.reporte where id = p_reporte_id for update;
  update public.reporte
     set estado = 'ACTIVO', caduca_en = now() + interval '30 days'
   where id = p_reporte_id and usuario_id = auth.uid() and estado in ('ACTIVO', 'CADUCADO')
  returning caduca_en into v_caduca;
  if v_caduca is null then
    raise exception 'NO_DISPONIBLE' using hint = 'Solo se renuevan reportes propios activos o caducados.';
  end if;
  return v_caduca;
end;
$$;

-- caducar_reportes (pg_cron diaria): ACTIVO con caduca_en < now() pasa a CADUCADO.
-- El aviso al dueño lo envía el webhook del trigger webhook_caducado.
create or replace function public.caducar_reportes()
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_n integer;
begin
  with vencidos as (
    select id from public.reporte
     where estado = 'ACTIVO' and caduca_en < now()
     order by id
     for update skip locked)
  update public.reporte r set estado = 'CADUCADO'
    from vencidos v where r.id = v.id;
  get diagnostics v_n = row_count;
  return v_n;
end;
$$;

-- -----------------------------------------------------------------------------
-- Conversaciones
-- -----------------------------------------------------------------------------
create or replace function public.listar_conversaciones()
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
  ultimo_es_mio     boolean)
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
         m.contenido, m.enviado_en, m.emisor_id = auth.uid()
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
-- Moderación de denuncias (RF-18, CU-16): solo rol ADMIN.
-- -----------------------------------------------------------------------------
create or replace function public.listar_denuncias()
returns table (
  reporte_id      uuid,
  cantidad        integer,
  motivo          text,
  motivos         text[],
  detalles        text[],
  primera_en      timestamptz,
  ultima_en       timestamptz,
  autor_nombre    text,
  autor_suspendido_hasta timestamptz)
language plpgsql
stable
security definer
set search_path = ''
as $$
begin
  if not public.es_admin() then
    raise exception 'NO_AUTORIZADO';
  end if;
  return query
  select d.reporte_id, count(*)::integer,
         mode() within group (order by d.motivo),
         array_agg(d.motivo order by d.creada_en),
         array_remove(array_agg(d.detalle order by d.creada_en), null),
         min(d.creada_en), max(d.creada_en),
         p.nombre_visible, p.suspendido_hasta
  from public.denuncia d
  join public.reporte r on r.id = d.reporte_id
  join public.perfil p on p.id = r.usuario_id
  where d.estado = 'PENDIENTE'
  group by d.reporte_id, p.nombre_visible, p.suspendido_hasta
  order by min(d.creada_en);
end;
$$;

create or replace function public.resolver_denuncia(
  p_reporte_id uuid,
  p_acepta     boolean,
  p_accion     text default null,          -- 'OCULTAR' o 'SUSPENDER'
  p_hasta      timestamptz default null)   -- fecha de término de la suspensión
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_autor uuid;
  v_n     integer;
begin
  if not public.es_admin() then
    raise exception 'NO_AUTORIZADO';
  end if;

  select usuario_id into v_autor from public.reporte where id = p_reporte_id for update;
  if not found then
    raise exception 'NO_ENCONTRADO';
  end if;

  if p_acepta then
    if p_accion not in ('OCULTAR', 'SUSPENDER') then
      raise exception 'ACCION_INVALIDA';
    end if;
    if p_accion = 'SUSPENDER' then
      if p_hasta is null or p_hasta <= now() then
        raise exception 'FECHA_INVALIDA' using hint = 'La suspensión debe terminar en una fecha futura.';
      end if;
      if v_autor = auth.uid() then
        raise exception 'NO_PERMITIDO' using hint = 'No puedes suspender tu propia cuenta.';
      end if;
      update public.perfil set suspendido_hasta = p_hasta where id = v_autor;
    end if;
    -- Ocultar el reporte no se notifica a su autor.
    update public.reporte set estado = 'OCULTO' where id = p_reporte_id and estado <> 'OCULTO';
  end if;

  update public.denuncia
     set estado = case when p_acepta then 'ACEPTADA' else 'RECHAZADA' end,
         accion = case when p_acepta then p_accion end,
         revisada_por = auth.uid(),
         revisada_en = now()
   where reporte_id = p_reporte_id and estado = 'PENDIENTE';
  get diagnostics v_n = row_count;
  return v_n;
end;
$$;

-- -----------------------------------------------------------------------------
-- Permisos de ejecución: solo usuarios autenticados.
-- -----------------------------------------------------------------------------
revoke execute on function
  public.estado_cuenta(), public.registrar_dispositivo(text), public.quitar_dispositivo(text),
  public.normalizar_termino(text, text), public.interpretar_busqueda(text),
  public.buscar_reportes(double precision, double precision, integer, text, smallint, smallint, smallint, smallint, timestamptz),
  public.mi_ubicacion_exacta(uuid),
  public.publicar_reporte(uuid, text, smallint, smallint, smallint, smallint, text, text, boolean, timestamptz, double precision, double precision, text[], jsonb),
  public.editar_reporte(uuid, smallint, smallint, smallint, smallint, text, text, boolean, timestamptz, double precision, double precision),
  public.previsualizar_coincidencias(smallint, smallint, smallint, smallint, text, timestamptz, double precision, double precision, text[]),
  public.listar_coincidencias(), public.detalle_coincidencia(uuid),
  public.confirmar_coincidencia(uuid), public.descartar_coincidencia(uuid),
  public.solicitar_contacto(uuid), public.responder_contacto(uuid, boolean),
  public.marcar_reencontrado(uuid, uuid), public.renovar_reporte(uuid), public.caducar_reportes(),
  public.listar_conversaciones(), public.listar_denuncias(),
  public.resolver_denuncia(uuid, boolean, text, timestamptz)
  from public, anon;

grant execute on function
  public.estado_cuenta(), public.registrar_dispositivo(text), public.quitar_dispositivo(text),
  public.normalizar_termino(text, text), public.interpretar_busqueda(text),
  public.buscar_reportes(double precision, double precision, integer, text, smallint, smallint, smallint, smallint, timestamptz),
  public.mi_ubicacion_exacta(uuid),
  public.publicar_reporte(uuid, text, smallint, smallint, smallint, smallint, text, text, boolean, timestamptz, double precision, double precision, text[], jsonb),
  public.editar_reporte(uuid, smallint, smallint, smallint, smallint, text, text, boolean, timestamptz, double precision, double precision),
  public.previsualizar_coincidencias(smallint, smallint, smallint, smallint, text, timestamptz, double precision, double precision, text[]),
  public.listar_coincidencias(), public.detalle_coincidencia(uuid),
  public.confirmar_coincidencia(uuid), public.descartar_coincidencia(uuid),
  public.solicitar_contacto(uuid), public.responder_contacto(uuid, boolean),
  public.marcar_reencontrado(uuid, uuid), public.renovar_reporte(uuid),
  public.listar_conversaciones(), public.listar_denuncias(),
  public.resolver_denuncia(uuid, boolean, text, timestamptz)
  to authenticated;

-- caducar_reportes solo la ejecuta pg_cron (rol postgres).
revoke execute on function public.caducar_reportes() from authenticated;
