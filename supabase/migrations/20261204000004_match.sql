-- =============================================================================
-- EntrePatitas · Migración 4: lógica de coincidencia (match) y webhooks
-- Informe 2: «Lógica de Coincidencia», «Diseño del Algoritmo de Coincidencia»
-- (Tablas 1, 21 y 22) y subproceso de evaluación y notificación (Figura 7).
-- =============================================================================

-- -----------------------------------------------------------------------------
-- Etapa 2: puntaje de similitud. Cada criterio aporta un valor entre 0 y 1
-- multiplicado por su peso (Tabla 1). Se devuelve el aporte de cada criterio.
-- -----------------------------------------------------------------------------
create or replace function public.componentes_puntaje(
  p_color_a     smallint, p_color_b     smallint,
  p_tamano_a    smallint, p_tamano_b    smallint,
  p_etiquetas_a text[],   p_etiquetas_b text[],
  p_sexo_a      text,     p_sexo_b      text,
  p_raza_a      smallint, p_raza_b      smallint,
  p_distancia_m double precision)
returns table (color numeric, tamano numeric, etiquetas numeric, sexo numeric, raza numeric, cercania numeric)
language plpgsql
stable
set search_path = ''
as $$
declare
  v_orden_a smallint;
  v_orden_b smallint;
  v_union   integer;
  v_comun   integer;
  v_raza_a  public.raza%rowtype;
  v_raza_b  public.raza%rowtype;
begin
  -- Color (30 %): 1 si el color normalizado es el mismo; 0 en otro caso.
  color := case when p_color_a = p_color_b then 30 else 0 end;

  -- Tamaño (20 %): 1 si es el mismo; 0,5 si es el tamaño contiguo; 0 en otro caso.
  select orden into v_orden_a from public.tamano where id = p_tamano_a;
  select orden into v_orden_b from public.tamano where id = p_tamano_b;
  tamano := case
    when p_tamano_a = p_tamano_b then 20
    when abs(v_orden_a - v_orden_b) = 1 then 10
    else 0 end;

  -- Etiquetas confirmadas (15 %): índice de Jaccard.
  select count(*) into v_union
  from (select unnest(coalesce(p_etiquetas_a, '{}')) union select unnest(coalesce(p_etiquetas_b, '{}'))) u;
  select count(*) into v_comun
  from (select unnest(coalesce(p_etiquetas_a, '{}')) intersect select unnest(coalesce(p_etiquetas_b, '{}'))) i;
  etiquetas := case when v_union = 0 then 0 else round(15.0 * v_comun / v_union, 2) end;

  -- Sexo (15 %): 1 si coincide; 0,5 si alguno es desconocido; 0 si difiere.
  sexo := case
    when p_sexo_a = 'DESCONOCIDO' or p_sexo_b = 'DESCONOCIDO' then 7.5
    when p_sexo_a = p_sexo_b then 15
    else 0 end;

  -- Raza (10 %): 0,5 si alguna es mestiza o no informada; 1 si coincide; 0 si difiere.
  select * into v_raza_a from public.raza where id = p_raza_a;
  select * into v_raza_b from public.raza where id = p_raza_b;
  raza := case
    when p_raza_a is null or p_raza_b is null
         or v_raza_a.es_mestizo or v_raza_b.es_mestizo
         or v_raza_a.es_otra or v_raza_b.es_otra then 5
    when p_raza_a = p_raza_b then 10
    else 0 end;

  -- Cercanía (10 %): 1 − distancia ÷ 5.000 m.
  cercania := round((10 * greatest(0, 1 - p_distancia_m / 5000.0))::numeric, 2);

  return next;
end;
$$;

create or replace function public.calcular_puntaje(
  p_color_a     smallint, p_color_b     smallint,
  p_tamano_a    smallint, p_tamano_b    smallint,
  p_etiquetas_a text[],   p_etiquetas_b text[],
  p_sexo_a      text,     p_sexo_b      text,
  p_raza_a      smallint, p_raza_b      smallint,
  p_distancia_m double precision)
returns numeric
language sql
stable
set search_path = ''
as $$
  select round(c.color + c.tamano + c.etiquetas + c.sexo + c.raza + c.cercania, 2)
  from public.componentes_puntaje(p_color_a, p_color_b, p_tamano_a, p_tamano_b,
                                  p_etiquetas_a, p_etiquetas_b, p_sexo_a, p_sexo_b,
                                  p_raza_a, p_raza_b, p_distancia_m) c;
$$;

create or replace function public.etiquetas_de(p_reporte_id uuid)
returns text[]
language sql
stable
set search_path = ''
as $$
  select coalesce(array_agg(etiqueta), '{}') from public.reporte_etiqueta where reporte_id = p_reporte_id;
$$;

-- -----------------------------------------------------------------------------
-- Etapa 1: filtros rígidos. Reportes activos del tipo opuesto, de la misma especie,
-- a 5 km o menos y con la fecha del hallazgo dentro de la ventana de la pérdida:
-- desde 2 días antes de publicarse la pérdida hasta su vencimiento (publicación +
-- 30 días; se extiende si el dueño renueva el reporte).
-- -----------------------------------------------------------------------------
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
    and (p_excluir_usuario is null or r.usuario_id <> p_excluir_usuario);
$$;

-- -----------------------------------------------------------------------------
-- evaluar_coincidencias: se ejecuta al insertar o renovar un reporte activo.
-- Toma un bloqueo por especie (Tabla 22) y registra como PROPUESTA las
-- coincidencias con puntaje ≥ 70, sin duplicar las existentes.
-- -----------------------------------------------------------------------------
create or replace function public.evaluar_coincidencias(p_reporte_id uuid)
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_nuevo     public.reporte%rowtype;
  v_otro      public.reporte%rowtype;
  v_cand      record;
  v_puntaje   numeric;
  v_etiq_n    text[];
  v_insertadas integer := 0;
  v_filas     integer;
begin
  select * into v_nuevo from public.reporte where id = p_reporte_id;
  if not found or v_nuevo.estado <> 'ACTIVO' then
    return 0;
  end if;

  -- Serializa la evaluación por especie: la segunda transacción espera y su consulta,
  -- que comienza después, ya ve el reporte confirmado por la primera.
  perform pg_advisory_xact_lock(7311, v_nuevo.especie_id);

  v_etiq_n := public.etiquetas_de(v_nuevo.id);

  for v_cand in
    select * from public.candidatos_coincidencia(
      v_nuevo.tipo, v_nuevo.especie_id, v_nuevo.ubicacion,
      v_nuevo.creado_en, v_nuevo.caduca_en, v_nuevo.fecha_evento, v_nuevo.usuario_id)
  loop
    select * into v_otro from public.reporte where id = v_cand.id;
    v_puntaje := public.calcular_puntaje(
      v_nuevo.color_id, v_otro.color_id, v_nuevo.tamano_id, v_otro.tamano_id,
      v_etiq_n, public.etiquetas_de(v_otro.id), v_nuevo.sexo, v_otro.sexo,
      v_nuevo.raza_id, v_otro.raza_id, v_cand.distancia_m);

    if v_puntaje >= 70 then
      insert into public.coincidencia (reporte_perdida_id, reporte_hallazgo_id, puntaje, distancia_m)
      values (
        case when v_nuevo.tipo = 'PERDIDA' then v_nuevo.id else v_otro.id end,
        case when v_nuevo.tipo = 'HALLAZGO' then v_nuevo.id else v_otro.id end,
        v_puntaje, round(v_cand.distancia_m)::integer)
      on conflict (reporte_perdida_id, reporte_hallazgo_id) do nothing;   -- no repite descartadas
      get diagnostics v_filas = row_count;
      v_insertadas := v_insertadas + v_filas;
    end if;
  end loop;

  return v_insertadas;
end;
$$;

-- Trigger diferido: corre al confirmar la transacción, cuando las fotos y las etiquetas
-- del reporte ya fueron guardadas por publicar_reporte.
create or replace function public.trg_evaluar_coincidencias()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  if new.estado = 'ACTIVO' then
    perform public.evaluar_coincidencias(new.id);
  end if;
  return null;
end;
$$;

create constraint trigger evaluar_coincidencias
  after insert or update of estado, caduca_en, especie_id, color_id, tamano_id, raza_id,
                            sexo, fecha_evento, ubicacion
  on public.reporte
  deferrable initially deferred
  for each row execute function public.trg_evaluar_coincidencias();

-- Cuando un reporte deja de estar activo, sus coincidencias propuestas se descartan
-- (Figura 13: diagrama de estados de la coincidencia).
create or replace function public.trg_reporte_inactivo()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  if old.estado = 'ACTIVO' and new.estado <> 'ACTIVO' then
    update public.coincidencia
       set estado = 'DESCARTADA', resuelta_en = now()
     where (reporte_perdida_id = new.id or reporte_hallazgo_id = new.id)
       and estado = 'PROPUESTA';
  end if;
  return null;
end;
$$;

create trigger reporte_inactivo
  after update of estado on public.reporte
  for each row execute function public.trg_reporte_inactivo();

-- -----------------------------------------------------------------------------
-- Webhooks hacia la Edge Function notificar-coincidencia (pg_net, asíncrono:
-- la solicitud solo sale si la transacción se confirma).
-- -----------------------------------------------------------------------------
create or replace function privado.enviar_webhook(p_cuerpo jsonb)
returns void
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_url     text;
  v_secreto text;
begin
  select valor into v_url     from privado.ajuste where clave = 'webhook_url';
  select valor into v_secreto from privado.ajuste where clave = 'webhook_secreto';
  if v_url is null or v_secreto is null then
    return;
  end if;
  perform net.http_post(
    url     := v_url,
    body    := p_cuerpo,
    headers := jsonb_build_object('Content-Type', 'application/json', 'x-webhook-secret', v_secreto),
    timeout_milliseconds := 10000);
end;
$$;

-- Solo las filas realmente insertadas (ON CONFLICT DO NOTHING) disparan el webhook.
create or replace function public.trg_webhook_coincidencia()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  if tg_op = 'INSERT' then
    perform privado.enviar_webhook(jsonb_build_object('tipo', 'COINCIDENCIA', 'id', new.id));
  elsif new.contacto is distinct from old.contacto and new.contacto is not null then
    perform privado.enviar_webhook(jsonb_build_object('tipo', 'CONTACTO', 'id', new.id, 'contacto', new.contacto));
  end if;
  return null;
end;
$$;

create trigger webhook_coincidencia
  after insert or update of contacto on public.coincidencia
  for each row execute function public.trg_webhook_coincidencia();

create or replace function public.trg_webhook_conversacion()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  perform privado.enviar_webhook(jsonb_build_object('tipo', 'CONVERSACION', 'id', new.id));
  return null;
end;
$$;

create trigger webhook_conversacion
  after insert on public.conversacion
  for each row execute function public.trg_webhook_conversacion();

create or replace function public.trg_webhook_mensaje()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  perform privado.enviar_webhook(jsonb_build_object('tipo', 'MENSAJE', 'id', new.id));
  return null;
end;
$$;

create trigger webhook_mensaje
  after insert on public.mensaje
  for each row execute function public.trg_webhook_mensaje();

create or replace function public.trg_webhook_caducado()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  if old.estado = 'ACTIVO' and new.estado = 'CADUCADO' then
    perform privado.enviar_webhook(jsonb_build_object('tipo', 'CADUCADO', 'reporte_id', new.id));
  end if;
  return null;
end;
$$;

create trigger webhook_caducado
  after update of estado on public.reporte
  for each row execute function public.trg_webhook_caducado();

revoke execute on function
  public.componentes_puntaje(smallint, smallint, smallint, smallint, text[], text[], text, text, smallint, smallint, double precision),
  public.calcular_puntaje(smallint, smallint, smallint, smallint, text[], text[], text, text, smallint, smallint, double precision),
  public.etiquetas_de(uuid),
  public.candidatos_coincidencia(text, smallint, extensions.geography, timestamptz, timestamptz, timestamptz, uuid),
  public.evaluar_coincidencias(uuid),
  public.trg_evaluar_coincidencias(), public.trg_reporte_inactivo(), public.trg_webhook_coincidencia(),
  public.trg_webhook_conversacion(), public.trg_webhook_mensaje(), public.trg_webhook_caducado(),
  privado.enviar_webhook(jsonb)
  from public, anon, authenticated;
