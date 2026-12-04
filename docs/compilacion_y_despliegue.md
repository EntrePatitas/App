# Compilación y despliegue de EntrePatitas

Guía para compilar la aplicación Android, desplegar el backend en Supabase y ejecutar las pruebas.
Ningún archivo con credenciales forma parte del repositorio: todos se ignoran en `.gitignore`.

## 1. Estructura del repositorio

| Carpeta | Contenido |
|---|---|
| `app/` | Aplicación Android: Kotlin, Jetpack Compose y Material 3 |
| `app/src/main/java/cl/entrepatitas/app/domain` | Modelos, reglas y casos de uso, sin dependencias de Android (MVVM, capa de dominio) |
| `.../data/remoto` | Cliente de Supabase (Auth, PostgREST, Realtime, Storage y Functions), DTO y traducción de errores |
| `.../data/repositorio` | Implementaciones de los repositorios del dominio |
| `.../data/dispositivo` | Ubicación, cámara y galería, compresión sin EXIF, etiquetado con ML Kit y Palette, preferencias |
| `.../ui` | Tema (identidad Umbral), componentes, mapa con osmdroid, navegación y pantallas |
| `.../notificaciones` | Canales y servicio de Firebase Cloud Messaging |
| `app/src/test` | Pruebas unitarias con JUnit |
| `supabase/migrations` | Esquema, RLS, lógica del match, RPC, Storage, Realtime y tareas programadas |
| `supabase/functions` | Edge Functions `notificar-coincidencia` y `eliminar-cuenta` |
| `pruebas/backend` | Pruebas del backend en Python (puntaje, seguridad, concurrencia, notificaciones y rendimiento) |
| `docs/` | Esta guía y los resultados de las pruebas |

## 2. Requisitos

- **JDK 25** (Eclipse Adoptium). Gradle 9.8 y el Android Gradle Plugin 9.5 se descargan con el wrapper.
- **Android SDK** con la plataforma 37.1 (el plugin la instala si falta) y `platform-tools`.
- **Node.js 20 o superior**, solo para desplegar con la CLI de Supabase (`npx supabase`).
- **Python 3.11 o superior** con `requests`, solo para las pruebas del backend.

No se necesita Android Studio: todo se ejecuta desde la consola.

## 3. Configuración local

### 3.1 `local.properties` (en la raíz del repositorio)

```properties
sdk.dir=C:\\Users\\<usuario>\\AppData\\Local\\Android\\Sdk
supabase.url=https://<ref-del-proyecto>.supabase.co
supabase.key=<clave publicable sb_publishable_…>
google.webClientId=<id de cliente OAuth de tipo «Aplicación web»>
firma.properties=C:\\ruta\\a\\Credenciales\\firma-release.properties
```

Cada clave también puede venir de una variable de entorno con el mismo nombre en mayúsculas y
con guion bajo (`SUPABASE_URL`, `SUPABASE_KEY`, `GOOGLE_WEBCLIENTID`, `FIRMA_PROPERTIES`), útil en integración continua.

### 3.2 Firebase

Copiar `google-services.json` (proyecto de Firebase de EntrePatitas, paquete `cl.entrepatitas.app`)
en `app/google-services.json`.

### 3.3 Firma de la versión release

`firma-release.properties` indica el almacén de claves, relativo a su propia carpeta:

```properties
storeFile=entrepatitas-release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Si `firma.properties` no está configurado, la versión release se compila sin firmar.

## 4. Compilar la aplicación

```bash
./gradlew :app:testDebugUnitTest      # pruebas unitarias
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease        # app/build/outputs/apk/release/app-release.apk (firmado)
```

Instalar en un dispositivo o emulador:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

Para revisar la firma del APK:

```bash
apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
```

### Inicio de sesión con Google

La app usa Credential Manager con el `google.webClientId`. Para que el selector nativo de cuentas
funcione, el proyecto de Google Cloud que contiene ese cliente debe tener además un cliente OAuth de
tipo **Android** con el paquete `cl.entrepatitas.app` y la huella SHA-1 del certificado con que se
firma el APK (la de la clave release y, para pruebas, la de la clave de depuración). Si el selector
nativo no está disponible, la app abre el inicio de sesión de Google en el navegador y vuelve con el
enlace `cl.entrepatitas.app://auth-callback`, que debe estar en la lista de URL de redirección de
Supabase Auth.

## 5. Desplegar el backend en Supabase

Todas las órdenes se ejecutan en la raíz del repositorio con un token de acceso personal:

```bash
export SUPABASE_ACCESS_TOKEN=<token sbp_…>
REF=<ref-del-proyecto>
```

### 5.1 Base de datos

Las migraciones se aplican en orden; crean extensiones (PostGIS, pg_net, pg_cron), tablas,
políticas RLS, la lógica del match, las RPC, las políticas de Storage, la publicación de Realtime
y la tarea diaria de caducidad.

```bash
npx supabase link --project-ref $REF
npx supabase db push
```

Después, registrar la URL y el secreto del webhook que usan los triggers (`privado.ajuste`), desde el
editor SQL del panel:

```sql
insert into privado.ajuste (clave, valor) values
  ('webhook_url', 'https://<ref>.supabase.co/functions/v1/notificar-coincidencia'),
  ('webhook_secreto', '<el mismo valor que WEBHOOK_SECRET>')
on conflict (clave) do update set valor = excluded.valor;
```

### 5.2 Edge Functions y secretos

```bash
npx supabase secrets set --project-ref $REF \
  WEBHOOK_SECRET=<secreto> \
  FCM_SERVICE_ACCOUNT="$(cat ruta/a/cuenta-de-servicio-firebase.json)"
npx supabase functions deploy notificar-coincidencia --project-ref $REF --no-verify-jwt
npx supabase functions deploy eliminar-cuenta --project-ref $REF
```

`notificar-coincidencia` no verifica JWT porque la llaman los triggers de la base; en su lugar exige
la cabecera `x-webhook-secret`. `eliminar-cuenta` sí exige la sesión del usuario.

### 5.3 Autenticación

En **Authentication → URL Configuration**, agregar `cl.entrepatitas.app://auth-callback` a las URL de
redirección. En **Authentication → Providers → Google**, registrar el ID y el secreto del cliente web.

### 5.4 Cuentas ADMIN

Las cuentas se registran como cualquier usuario y luego se les asigna el rol desde el editor SQL:

```sql
update public.perfil set rol = 'ADMIN'
where id = (select id from auth.users where email = '<correo>');
```

## 6. Pruebas

| Tipo | Orden | Resultado esperado |
|---|---|---|
| Unitarias (JUnit) | `./gradlew :app:testDebugUnitTest` | Informe en `app/build/reports/tests/testDebugUnitTest/index.html` |
| Backend | `cd pruebas/backend && python pruebas_backend.py` | Resumen en consola y JSON en `pruebas/backend/resultados/` |

Los resultados de la última ejecución del backend están en
[`resultados_pruebas_backend.md`](resultados_pruebas_backend.md).

## 7. Decisiones técnicas relevantes

- **Mapa:** OpenStreetMap con osmdroid. Los teselados se descargan de los servidores de OpenStreetMap
  con un agente de usuario propio y se guardan en caché; la atribución «© OpenStreetMap» siempre está visible.
- **Ubicación aproximada:** la base guarda el punto exacto y publica una zona desplazada al azar de
  hasta 250 m (`ubicacion_aprox`); el mapa solo dibuja esa zona.
- **Etiquetado asistido:** ML Kit (Image Labeling) sugiere especie y rasgos; ML Kit (Subject
  Segmentation) separa al animal del fondo y Palette agrupa sus colores, que se llevan al catálogo con
  distancia CIELAB. El usuario confirma o corrige todo antes de publicar.
- **Fotos:** se reducen a 1.600 px, se recomprimen en JPEG y se eliminan los metadatos EXIF antes de
  subirlas a un bucket privado; se descargan con la sesión del usuario.
- **Sin ofuscación en release:** supabase-kt, Ktor y kotlinx.serialization dependen de reflexión y
  serializadores generados; se dejó `isMinifyEnabled = false` para evitar errores en tiempo de ejecución.
