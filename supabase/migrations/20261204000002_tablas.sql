-- =============================================================================
-- EntrePatitas · Migración 2: tablas del dominio
-- Informe 2: Figura 20 (modelo entidad-relación) y Tablas 17, 18 y 19 (diccionario).
-- =============================================================================

-- -----------------------------------------------------------------------------
-- perfil: extiende auth.users. El correo nunca queda en una tabla consultable.
-- -----------------------------------------------------------------------------
create table public.perfil (
  id               uuid primary key references auth.users (id) on delete cascade,
  nombre_visible   text not null check (char_length(btrim(nombre_visible)) between 2 and 40),
  rol              text not null default 'USUARIO' check (rol in ('USUARIO', 'ADMIN')),
  suspendido_hasta timestamptz,
  creado_en        timestamptz not null default now()
);

-- Crea el perfil al registrarse (correo y contraseña o Google).
create or replace function public.crear_perfil()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_nombre text;
begin
  v_nombre := btrim(coalesce(
    new.raw_user_meta_data ->> 'nombre_visible',
    new.raw_user_meta_data ->> 'full_name',
    new.raw_user_meta_data ->> 'name',
    split_part(new.email, '@', 1)));
  if char_length(v_nombre) < 2 then v_nombre := 'Vecino'; end if;
  insert into public.perfil (id, nombre_visible) values (new.id, left(v_nombre, 40))
  on conflict (id) do nothing;
  return new;
end;
$$;

create trigger al_crear_usuario
  after insert on auth.users
  for each row execute function public.crear_perfil();

-- -----------------------------------------------------------------------------
-- reporte (Tabla 17): un único reporte con atributo de tipo.
-- -----------------------------------------------------------------------------
create table public.reporte (
  id              uuid primary key default gen_random_uuid(),
  usuario_id      uuid not null references public.perfil (id) on delete cascade,
  tipo            text not null check (tipo in ('PERDIDA', 'HALLAZGO')),
  especie_id      smallint not null references public.especie (id),
  color_id        smallint not null references public.color (id),
  tamano_id       smallint not null references public.tamano (id),
  raza_id         smallint references public.raza (id),
  sexo            text not null default 'DESCONOCIDO' check (sexo in ('MACHO', 'HEMBRA', 'DESCONOCIDO')),
  nombre_mascota  text check (nombre_mascota is null or char_length(btrim(nombre_mascota)) between 1 and 30),
  con_responsable boolean,
  fecha_evento    timestamptz not null,
  ubicacion       extensions.geography(Point, 4326) not null,
  ubicacion_aprox extensions.geography(Point, 4326) not null,
  estado          text not null default 'ACTIVO' check (estado in ('ACTIVO', 'REENCONTRADO', 'CADUCADO', 'OCULTO')),
  caduca_en       timestamptz not null default now() + interval '30 days',
  creado_en       timestamptz not null default now(),
  actualizado_en  timestamptz not null default now(),
  -- con_responsable: NULL en PERDIDA y NOT NULL en HALLAZGO.
  constraint con_responsable_segun_tipo check (
    (tipo = 'PERDIDA' and con_responsable is null) or (tipo = 'HALLAZGO' and con_responsable is not null)),
  -- nombre_mascota: solo en reportes de pérdida.
  constraint nombre_solo_en_perdida check (tipo = 'PERDIDA' or nombre_mascota is null)
);

create index reporte_ubicacion_gix       on public.reporte using gist (ubicacion);
create index reporte_ubicacion_aprox_gix on public.reporte using gist (ubicacion_aprox);
create index reporte_match_idx           on public.reporte (especie_id, tipo, estado);
create index reporte_usuario_idx         on public.reporte (usuario_id);
create index reporte_caduca_idx          on public.reporte (caduca_en) where estado = 'ACTIVO';

-- Validaciones que dependen de otras tablas o de la hora actual.
create or replace function public.validar_reporte()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  v_dentro boolean;
begin
  -- Fecha del evento no futura (tolerancia de 5 minutos por diferencias de reloj).
  if new.fecha_evento > now() + interval '5 minutes' then
    raise exception 'FECHA_FUTURA' using hint = 'La fecha de la pérdida o del avistamiento no puede ser futura.';
  end if;

  -- La raza debe pertenecer a la especie.
  if new.raza_id is not null and not exists (
      select 1 from public.raza r where r.id = new.raza_id and r.especie_id = new.especie_id) then
    raise exception 'RAZA_NO_CORRESPONDE' using hint = 'La raza no corresponde a la especie.';
  end if;

  -- RNF-08: el pin debe estar dentro del área de servicio.
  if tg_op = 'INSERT' or new.ubicacion is distinct from old.ubicacion then
    select extensions.st_dwithin(new.ubicacion, a.centro, a.radio_m) into v_dentro
    from public.area_servicio a where a.id = 1;
    if not coalesce(v_dentro, false) then
      raise exception 'FUERA_DEL_AREA' using hint = 'El lugar está fuera del área de servicio de San Fernando.';
    end if;

    -- Zona aproximada: centro desplazado al azar, en dirección y distancia, a no más
    -- de 250 m del pin. Se genera una sola vez por ubicación (Seguridad y Privacidad).
    new.ubicacion_aprox := extensions.st_project(
      new.ubicacion,
      250 * sqrt(random()) * 0.98,          -- distribución uniforme dentro del círculo
      radians(random() * 360))::extensions.geography;
  end if;

  if tg_op = 'UPDATE' then
    new.actualizado_en := now();
  end if;
  return new;
end;
$$;

create trigger validar_reporte
  before insert or update on public.reporte
  for each row execute function public.validar_reporte();

-- -----------------------------------------------------------------------------
-- foto (Tabla 19): máximo tres fotos por reporte.
-- -----------------------------------------------------------------------------
create table public.foto (
  id           uuid primary key default gen_random_uuid(),
  reporte_id   uuid not null references public.reporte (id) on delete cascade,
  ruta_storage text not null unique,
  orden        smallint not null check (orden between 1 and 3),
  unique (reporte_id, orden)
);

-- -----------------------------------------------------------------------------
-- reporte_etiqueta (Tabla 19): solo etiquetas confirmadas por el usuario.
-- -----------------------------------------------------------------------------
create table public.reporte_etiqueta (
  reporte_id uuid not null references public.reporte (id) on delete cascade,
  etiqueta   text not null check (etiqueta = public.limpiar_texto(etiqueta)),
  origen     text not null check (origen in ('MLKIT', 'PALETTE')),
  primary key (reporte_id, etiqueta)
);

-- -----------------------------------------------------------------------------
-- coincidencia, conversacion y mensaje (Tabla 18)
-- -----------------------------------------------------------------------------
create table public.coincidencia (
  id                  uuid primary key default gen_random_uuid(),
  reporte_perdida_id  uuid not null references public.reporte (id) on delete cascade,
  reporte_hallazgo_id uuid not null references public.reporte (id) on delete cascade,
  puntaje             numeric(5, 2) not null check (puntaje between 0 and 100),
  distancia_m         integer not null check (distancia_m >= 0),
  estado              text not null default 'PROPUESTA' check (estado in ('PROPUESTA', 'CONFIRMADA', 'DESCARTADA')),
  contacto            text check (contacto in ('SOLICITADO', 'ACEPTADO', 'RECHAZADO')),
  notificada_en       timestamptz,
  creada_en           timestamptz not null default now(),
  resuelta_en         timestamptz,
  unique (reporte_perdida_id, reporte_hallazgo_id)
);

create index coincidencia_hallazgo_idx on public.coincidencia (reporte_hallazgo_id);

create table public.conversacion (
  id              uuid primary key default gen_random_uuid(),
  coincidencia_id uuid not null unique references public.coincidencia (id) on delete cascade,
  creada_en       timestamptz not null default now(),
  cerrada_en      timestamptz
);

create table public.mensaje (
  id              uuid primary key default gen_random_uuid(),
  conversacion_id uuid not null references public.conversacion (id) on delete cascade,
  emisor_id       uuid not null references public.perfil (id) on delete cascade,
  -- Largo máximo definido en la implementación: 1.000 caracteres.
  contenido       text not null check (char_length(btrim(contenido)) between 1 and 1000),
  enviado_en      timestamptz not null default now()
);

create index mensaje_conversacion_idx on public.mensaje (conversacion_id, enviado_en);

-- -----------------------------------------------------------------------------
-- denuncia (Tabla 19)
-- -----------------------------------------------------------------------------
create table public.denuncia (
  id             uuid primary key default gen_random_uuid(),
  reporte_id     uuid not null references public.reporte (id) on delete cascade,
  denunciante_id uuid not null references public.perfil (id) on delete cascade,
  motivo         text not null check (motivo in ('FALSA', 'ESTAFA', 'OTRO')),
  detalle        text check (detalle is null or char_length(detalle) <= 300),
  estado         text not null default 'PENDIENTE' check (estado in ('PENDIENTE', 'ACEPTADA', 'RECHAZADA')),
  accion         text check (accion in ('OCULTAR', 'SUSPENDER')),
  revisada_por   uuid references public.perfil (id) on delete set null,
  revisada_en    timestamptz,
  creada_en      timestamptz not null default now(),
  unique (reporte_id, denunciante_id)
);

create index denuncia_pendiente_idx on public.denuncia (estado, creada_en);

-- -----------------------------------------------------------------------------
-- dispositivo (Tabla 19): tokens de Firebase Cloud Messaging.
-- -----------------------------------------------------------------------------
create table public.dispositivo (
  usuario_id     uuid not null references public.perfil (id) on delete cascade,
  token_fcm      text not null unique,
  actualizado_en timestamptz not null default now()
);

create index dispositivo_usuario_idx on public.dispositivo (usuario_id);
