-- =============================================================================
-- EntrePatitas · Migración 1: extensiones, catálogos cerrados y área de servicio
-- Informe 2: «Catálogos cerrados y área de servicio», Tabla 19 (sinonimo, area_servicio)
-- y Tabla 20 (equivalencias base para normalizar términos).
-- =============================================================================

create extension if not exists postgis  with schema extensions;
create extension if not exists unaccent with schema extensions;
create extension if not exists pg_net   with schema extensions;
create extension if not exists pg_cron;

-- Esquema no expuesto por la API: ajustes internos (URL y secreto del webhook).
create schema if not exists privado;
revoke all on schema privado from public, anon, authenticated;

create table privado.ajuste (
  clave text primary key,
  valor text not null
);

-- -----------------------------------------------------------------------------
-- Catálogos cerrados (vocabulario controlado)
-- -----------------------------------------------------------------------------
create table public.especie (
  id     smallint primary key,
  nombre text not null unique
);

create table public.color (
  id     smallint primary key,
  nombre text not null unique,
  -- Color de referencia en RGB: la sugerencia de Palette se asigna al más cercano.
  hex    text not null check (hex ~ '^#[0-9A-F]{6}$'),
  orden  smallint not null
);

create table public.tamano (
  id     smallint primary key,
  nombre text not null unique,
  -- Orden 1, 2, 3: dos tamaños son contiguos si sus órdenes difieren en 1 (Tabla 21).
  orden  smallint not null unique,
  rango_perro text not null,
  rango_gato  text not null
);

create table public.raza (
  id          smallint primary key,
  especie_id  smallint not null references public.especie (id),
  nombre      text not null,
  -- Mestizo o doméstico sin raza definida: puntaje 0,5 en el criterio raza.
  es_mestizo  boolean not null default false,
  -- «Otra raza»: equivale a una raza no informada para el puntaje.
  es_otra     boolean not null default false,
  orden       smallint not null,
  unique (especie_id, nombre)
);

insert into public.especie (id, nombre) values (1, 'Perro'), (2, 'Gato');

insert into public.color (id, nombre, hex, orden) values
  (1, 'Blanco',              '#F2F0EA', 1),
  (2, 'Negro',               '#1E1E1E', 2),
  (3, 'Gris',                '#8C8C8C', 3),
  (4, 'Crema',               '#E6D2A8', 4),
  (5, 'Amarillo/anaranjado', '#D9962B', 5),
  (6, 'Café',                '#6E4527', 6),
  (7, 'Rojo',                '#A3452A', 7);

insert into public.tamano (id, nombre, orden, rango_perro, rango_gato) values
  (1, 'Pequeño', 1, 'hasta 10 kg',              'hasta 3,5 kg'),
  (2, 'Mediano', 2, 'sobre 10 y hasta 25 kg',   'sobre 3,5 y hasta 5,5 kg'),
  (3, 'Grande',  3, 'sobre 25 kg',              'sobre 5,5 kg');

insert into public.raza (id, especie_id, nombre, es_mestizo, es_otra, orden) values
  -- Perros
  (1,  1, 'Mestizo',            true,  false, 1),
  (2,  1, 'Poodle',             false, false, 2),
  (3,  1, 'Pastor Alemán',      false, false, 3),
  (4,  1, 'Yorkshire Terrier',  false, false, 4),
  (5,  1, 'Dachshund',          false, false, 5),
  (6,  1, 'Beagle',             false, false, 6),
  (7,  1, 'Labrador Retriever', false, false, 7),
  (8,  1, 'Golden Retriever',   false, false, 8),
  (9,  1, 'Bulldog Francés',    false, false, 9),
  (10, 1, 'Chihuahua',          false, false, 10),
  (11, 1, 'Schnauzer',          false, false, 11),
  (12, 1, 'Pug',                false, false, 12),
  (13, 1, 'Shih Tzu',           false, false, 13),
  (14, 1, 'Cocker Spaniel',     false, false, 14),
  (15, 1, 'Border Collie',      false, false, 15),
  (16, 1, 'Husky Siberiano',    false, false, 16),
  (17, 1, 'Fox Terrier',        false, false, 17),
  (18, 1, 'Boxer',              false, false, 18),
  (19, 1, 'Rottweiler',         false, false, 19),
  (20, 1, 'Pitbull',            false, false, 20),
  (49, 1, 'Otra raza',          false, true,  99),
  -- Gatos
  (50, 2, 'Doméstico de pelo corto', true,  false, 1),
  (51, 2, 'Doméstico de pelo largo', true,  false, 2),
  (52, 2, 'Siamés',                  false, false, 3),
  (53, 2, 'Persa',                   false, false, 4),
  (54, 2, 'Europeo',                 false, false, 5),
  (55, 2, 'Angora',                  false, false, 6),
  (56, 2, 'Maine Coon',              false, false, 7),
  (57, 2, 'Bengalí',                 false, false, 8),
  (58, 2, 'Ragdoll',                 false, false, 9),
  (99, 2, 'Otra raza',               false, true,  99);

-- -----------------------------------------------------------------------------
-- Normalización de texto (Informe: «Normalización de colores y palabras»)
-- Limpieza: minúsculas, sin tildes, sin signos y sin espacios sobrantes.
-- -----------------------------------------------------------------------------
create or replace function public.limpiar_texto(p_texto text)
returns text
language sql
immutable
parallel safe
set search_path = ''
as $$
  select nullif(
    btrim(regexp_replace(
      regexp_replace(lower(extensions.unaccent('extensions.unaccent'::regdictionary, coalesce(p_texto, ''))),
                     '[^a-z0-9ñ ]', ' ', 'g'),
      '\s+', ' ', 'g')),
    '');
$$;

-- -----------------------------------------------------------------------------
-- Tabla de sinónimos (Tabla 19): cada término equivale a un único valor del catálogo.
-- -----------------------------------------------------------------------------
create table public.sinonimo (
  id         smallint generated always as identity primary key,
  termino    text not null check (termino = public.limpiar_texto(termino)),
  especie_id smallint references public.especie (id),
  color_id   smallint references public.color (id),
  tamano_id  smallint references public.tamano (id),
  raza_id    smallint references public.raza (id),
  categoria  text generated always as (
    case
      when especie_id is not null then 'ESPECIE'
      when color_id   is not null then 'COLOR'
      when tamano_id  is not null then 'TAMANO'
      else 'RAZA'
    end) stored,
  check (num_nonnulls(especie_id, color_id, tamano_id, raza_id) = 1),
  unique (categoria, termino)
);

-- Los propios nombres del catálogo también se reconocen como términos.
insert into public.sinonimo (termino, especie_id) select public.limpiar_texto(nombre), id from public.especie;
insert into public.sinonimo (termino, color_id)   select public.limpiar_texto(nombre), id from public.color where id <> 5;
insert into public.sinonimo (termino, tamano_id)  select public.limpiar_texto(nombre), id from public.tamano;
insert into public.sinonimo (termino, raza_id)    select public.limpiar_texto(nombre), id from public.raza where not es_otra;

-- Equivalencias base (Tabla 20) y variantes de escritura y género.
insert into public.sinonimo (termino, color_id) values
  ('blanca', 1), ('albo', 1), ('alba', 1), ('nieve', 1), ('blancos', 1), ('blancas', 1),
  ('negra', 2), ('azabache', 2), ('negros', 2), ('negras', 2),
  ('plomo', 3), ('plomizo', 3), ('plomiza', 3), ('ceniza', 3), ('plateado', 3), ('plateada', 3), ('gris', 3) ,
  ('beige', 4), ('marfil', 4), ('arena', 4), ('champana', 4),
  ('amarillo', 5), ('amarilla', 5), ('naranjo', 5), ('naranja', 5), ('anaranjado', 5), ('anaranjada', 5),
  ('dorado', 5), ('dorada', 5), ('rubio', 5), ('rubia', 5), ('miel', 5), ('amarillo anaranjado', 5),
  ('marron', 6), ('cafe claro', 6), ('cafe oscuro', 6), ('castano', 6), ('castana', 6),
  ('chocolate', 6), ('canela', 6), ('cafecito', 6),
  ('rojizo', 7), ('rojiza', 7), ('colorado', 7), ('colorada', 7), ('cobrizo', 7), ('cobriza', 7), ('roja', 7)
on conflict do nothing;

insert into public.sinonimo (termino, especie_id) values
  ('perra', 1), ('perrito', 1), ('perrita', 1), ('can', 1), ('cachorro de perro', 1), ('dog', 1),
  ('perros', 1), ('cachorro', 1), ('cachorra', 1),
  ('gata', 2), ('gatito', 2), ('gatita', 2), ('felino', 2), ('felina', 2), ('cat', 2), ('gatos', 2), ('michi', 2);

insert into public.sinonimo (termino, tamano_id) values
  ('chico', 1), ('chica', 1), ('mini', 1), ('toy', 1), ('pequena', 1), ('chiquito', 1), ('chiquita', 1),
  ('medio', 2), ('normal', 2), ('mediana', 2),
  ('gigante', 3), ('grandote', 3), ('grandota', 3);

insert into public.sinonimo (termino, raza_id) values
  ('quiltro', 1), ('quiltra', 1), ('mixto', 1), ('mixta', 1), ('cruza', 1), ('sin raza', 1), ('mestiza', 1),
  ('caniche', 2),
  ('ovejero aleman', 3), ('pastor', 3),
  ('salchicha', 5), ('perro salchicha', 5),
  ('yorkie', 4), ('yorkshire', 4),
  ('labrador', 7),
  ('golden', 8),
  ('bulldog', 9),
  ('husky', 16),
  ('siames', 52), ('siamesa', 52),
  ('persa', 53),
  ('europeo', 54), ('europea', 54),
  ('angora', 55)
on conflict do nothing;

-- -----------------------------------------------------------------------------
-- Área de servicio: círculo de 41 km que contiene la comuna de San Fernando.
-- Centro 34,75° S y 70,67° O (calculado sobre el límite comunal de OpenStreetMap).
-- -----------------------------------------------------------------------------
create table public.area_servicio (
  id      smallint primary key,
  nombre  text not null,
  centro  extensions.geography(Point, 4326) not null,
  radio_m integer not null check (radio_m = 41000)
);

insert into public.area_servicio (id, nombre, centro, radio_m)
values (1, 'Comuna de San Fernando',
        extensions.st_setsrid(extensions.st_makepoint(-70.67, -34.75), 4326)::extensions.geography,
        41000);
