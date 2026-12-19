<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/img/logo-negativo.svg">
    <img src="docs/img/logo.svg" alt="EntrePatitas" width="360">
  </picture>
</p>

<p align="center">
  Aplicación Android que ayuda a reunir mascotas perdidas con sus familias en San Fernando, Chile.
</p>

<p align="center">
  <a href="https://github.com/EntrePatitas/App/releases/latest/download/entrepatitas.apk"><b>Descargar APK</b></a> ·
  <a href="https://entrepatitas.github.io/Web/"><b>Sitio web</b></a> ·
  <a href="https://github.com/EntrePatitas/App/tree/main/docs"><b>Documentación</b></a>
</p>

## El problema

Cuando una mascota se pierde, quien la busca y quien la encuentra suelen avisar por separado y no siempre
llegan a verse:

- **Las publicaciones en redes sociales se pierden** entre el contenido nuevo.
- **Los afiches no indican si la mascota ya apareció**, y se deterioran o los retiran.

EntrePatitas reúne los reportes en un mapa, muestra su estado, los compara y avisa cuando podrían
corresponder al mismo animal.

## Pantallas

| Mapa | Publicar | Coincidencia | Chat |
|:---:|:---:|:---:|:---:|
| <img src="docs/img/mapa.png" alt="Mapa con reportes cercanos" width="200"> | <img src="docs/img/publicar.png" alt="Formulario con fotos y rasgos del animal" width="200"> | <img src="docs/img/coincidencia.png" alt="Detalle de una coincidencia con su puntaje" width="200"> | <img src="docs/img/chat.png" alt="Chat privado entre dos personas" width="200"> |

<sub>Capturas de la aplicación con datos de prueba.</sub>

## Funciones principales

- **Reportes** de mascotas perdidas, encontradas o vistas en la calle, con hasta 3 fotos.
- **Mapa** con búsqueda por radio y filtros. Muestra una zona aproximada, nunca el punto exacto.
- **Coincidencias automáticas** entre pérdidas y hallazgos, con aviso por notificación push.
- **Chat privado**, que se abre solo después de confirmar una coincidencia.
- **Sugerencia de rasgos** a partir de la foto, que la persona revisa antes de publicar.
- **Moderación** de denuncias, con ocultamiento de reportes y suspensión de cuentas.
- **Inicio de sesión** con correo o Google, y eliminación de la cuenta desde la app.

## Cómo se calcula una coincidencia

Se comparan reportes activos de tipo opuesto, de la misma especie y a no más de 5 km. Cada par recibe
un puntaje de 0 a 100 y se propone como coincidencia **desde 70 puntos**.

| Color | Tamaño | Rasgos de la foto | Sexo | Raza | Cercanía |
|:---:|:---:|:---:|:---:|:---:|:---:|
| 30 | 20 | 15 | 15 | 10 | 10 |

## Tecnologías

| Área | Herramientas |
|---|---|
| App | Kotlin, Jetpack Compose, Material 3, Koin, corrutinas |
| Backend | Supabase: Auth, Realtime, Storage y Edge Functions (TypeScript) |
| Base de datos | PostgreSQL, PostGIS, Row Level Security |
| Mapa | OpenStreetMap con osmdroid |
| Imágenes | ML Kit y Palette |
| Notificaciones | Firebase Cloud Messaging |
| Pruebas | JUnit y Python |

## Arquitectura

La app usa MVVM y separa la interfaz, el dominio y los datos. La lógica de coincidencias se ejecuta en la
base de datos.

```mermaid
flowchart LR
    UI["Interfaz<br/>Compose + ViewModel"] --> DOM["Dominio<br/>casos de uso y reglas"]
    DATA["Datos<br/>repositorios"] -. implementa .-> DOM
    DATA <--> SB["Supabase<br/>Auth, Realtime, Storage"]
    SB <--> DB[("PostgreSQL<br/>+ PostGIS")]
    DB -- coincidencia nueva --> EF["Edge Function"]
    EF --> FCM["Firebase Cloud<br/>Messaging"]
    FCM -- notificación --> UI
```

## Pruebas

| Tipo | Resultado |
|---|---|
| [Aceptación](https://github.com/EntrePatitas/App/blob/main/docs/resultados_pruebas_aceptacion.md) | 36 de 36 casos aprobados |
| [Backend](https://github.com/EntrePatitas/App/blob/main/docs/resultados_pruebas_backend.md): puntaje, seguridad, concurrencia y rendimiento | 47 de 47 pruebas aprobadas |
| Unitarias | 34 pruebas con JUnit |

En la prueba de rendimiento, 50 de 50 búsquedas sobre 500 reportes simulados respondieron en menos de
3 segundos (mediana: 303 ms). La interfaz, el mapa y las notificaciones se revisaron a mano en un emulador.

## Instalación

**Para usarla:** descarga el [APK](https://github.com/EntrePatitas/App/releases/latest/download/entrepatitas.apk)
en un teléfono con Android 8.0 o superior y autoriza la instalación.

**Para compilarla:** necesitas JDK 25, el SDK de Android y tus propias credenciales de Supabase y Firebase.
Configúralas según la [guía de compilación y despliegue](https://github.com/EntrePatitas/App/blob/main/docs/compilacion_y_despliegue.md)
y luego ejecuta:

```bash
git clone https://github.com/EntrePatitas/App.git
cd App
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

## Equipo

Proyecto de especialidad de la carrera Técnico en Programación y Análisis de Sistemas, AIEP San Fernando,
2026. Ambos integrantes participaron en el análisis del problema, la documentación, la programación y el QA.

- [Danilo Gaete](https://github.com/NoKimiSlayer)
- [Carlos Burgos](https://github.com/Choco3201)

## Créditos

- Datos del mapa: © colaboradores de [OpenStreetMap](https://www.openstreetmap.org/copyright) (ODbL).
