# Resultados de las pruebas del backend

Ejecución: 2026-12-04 22:29 UTC, contra el proyecto de Supabase de EntrePatitas, con cuentas y datos de prueba creados por el script y eliminados al terminar.

**Resultado: 47 de 47 pruebas aprobadas.**

Script: `pruebas/backend/pruebas_backend.py` (ver «Cómo ejecutarlas» al final).

## Criterios del Informe 2

| Criterio (Informe 2) | Meta | Resultado |
|---|---|---|
| Rendimiento (OE6) | ≥ 90 % de 50 búsquedas por radio, sobre 500 reportes simulados, en ≤ 3 s | 50/50 (100 %). Mediana 303 ms, máximo 1133 ms |
| Estabilidad | ≤ 5 % de operaciones con error | 0 de 138 (0.0 %) |
| Seguridad | RLS rechaza modificar reportes ajenos y leer chats ajenos | 22/22 pruebas de seguridad aprobadas |
| Control de concurrencia (Tabla 22) | Sin coincidencias, chats ni notificaciones duplicadas | 6/6 pruebas aprobadas |
| Puntaje (Tabla 1) | Pesos 30/20/15/15/10/10 | 12/12 casos con el valor esperado |

## 1. Puntaje de coincidencia (Tabla 1)

| Prueba | Resultado | Detalle |
|---|---|---|
| Todo igual, raza no informada, 0 m | Aprobada | esperado 95.0, obtenido 95.0 |
| Todo igual, misma raza definida, 0 m | Aprobada | esperado 100.0, obtenido 100.0 |
| Color distinto (0 de 30) | Aprobada | esperado 55.0, obtenido 55.0 |
| Tamaño contiguo (10 de 20) | Aprobada | esperado 75.0, obtenido 75.0 |
| Tamaño no contiguo (0 de 20) | Aprobada | esperado 65.0, obtenido 65.0 |
| Sexo desconocido (7,5 de 15) | Aprobada | esperado 77.5, obtenido 77.5 |
| Sexo distinto (0 de 15) | Aprobada | esperado 70.0, obtenido 70.0 |
| Raza mestiza (5 de 10) | Aprobada | esperado 80.0, obtenido 80.0 |
| Razas distintas (0 de 10) | Aprobada | esperado 75.0, obtenido 75.0 |
| Etiquetas: Jaccard 1 de 3 (5 de 15) | Aprobada | esperado 90.0, obtenido 90.0 |
| Cercanía a 2.500 m (5 de 10) | Aprobada | esperado 80.0, obtenido 80.0 |
| Cercanía a 5.000 m o más (0 de 10) | Aprobada | esperado 75.0, obtenido 75.0 |

## 2. Seguridad: RLS, Storage y permisos

| Prueba | Resultado | Detalle |
|---|---|---|
| Modificar un reporte ajeno (tabla) | Aprobada | sin cambios: HTTP 204 y el reporte quedó igual |
| Editar un reporte ajeno (RPC) | Aprobada | rechazado (400) |
| Borrar un reporte ajeno | Aprobada | sin cambios: HTTP 204 y el reporte sigue existiendo |
| Leer la ubicación exacta de un reporte ajeno | Aprobada | sin filas |
| Leer la tabla de reportes con la ubicación exacta | Aprobada | rechazado (403) |
| Leer mensajes de un chat ajeno | Aprobada | sin filas |
| Leer un chat ajeno | Aprobada | sin filas |
| Escribir en un chat ajeno | Aprobada | rechazado (403) |
| Suplantar al emisor de un mensaje | Aprobada | rechazado (403) |
| Confirmar una coincidencia ajena | Aprobada | rechazado (400) |
| Descartar la coincidencia siendo quien encontró (solo decide el dueño) | Aprobada | rechazado (400) |
| Listar denuncias sin ser ADMIN | Aprobada | rechazado (400) |
| Resolver denuncias sin ser ADMIN | Aprobada | rechazado (400) |
| Ejecutar una función interna del match | Aprobada | rechazado (403) |
| Subir una foto en la carpeta de otra persona | Aprobada | rechazado (400) |
| Registrarse como ADMIN modificando el perfil | Aprobada | rechazado (403) |
| Buscar reportes sin iniciar sesión | Aprobada | HTTP 401 |
| Ver la foto de un reporte activo | Aprobada | HTTP 200 |
| Ver la foto de un reporte oculto (otra cuenta, aun con la foto en caché) | Aprobada | HTTP 400, caché BYPASS |
| El autor sigue viendo la foto de su reporte oculto | Aprobada | HTTP 200 |
| La vista pública no incluye la ubicación exacta | Aprobada | columnas de ubicación: geo_aprox, lat_aprox, lng_aprox |
| La zona publicada queda a 250 m o menos del punto real | Aprobada | desplazamiento 222 m; el autor sí recupera su punto exacto: True |

## 3. Concurrencia (Tabla 22)

| Prueba | Resultado | Detalle |
|---|---|---|
| Publicaciones simultáneas compatibles (10 pares) | Aprobada | 10/10 pares con exactamente una coincidencia |
| Cinco confirmaciones simultáneas de la misma coincidencia | Aprobada | 1 conversación; ids devueltos distintos: 1 |
| Confirmar mientras se oculta el reporte (10 intentos) | Aprobada | 10/10 terminaron en un estado coherente |

## 4. Idempotencia

| Prueba | Resultado | Detalle |
|---|---|---|
| Confirmar de nuevo devuelve la conversación existente | Aprobada | |
| Reintento del webhook no repite la notificación | Aprobada | {"ok": true, "evento": "COINCIDENCIA", "resultado": {"omitida": "ya notificada"}} |
| Una coincidencia descartada no vuelve tras renovar el reporte | Aprobada | ['DESCARTADA'] |

## 5. Webhook y notificaciones push

| Prueba | Resultado | Detalle |
|---|---|---|
| La función rechaza llamadas sin secreto | Aprobada | HTTP 401 |
| La función rechaza un secreto incorrecto | Aprobada | HTTP 401 |
| El webhook notifica la coincidencia (notificada_en) | Aprobada | |
| Un token FCM inválido se elimina tras el envío | Aprobada | |
| El webhook de mensajes responde 200 | Aprobada | [200] |

## 6. Rendimiento

| Prueba | Resultado | Detalle |
|---|---|---|
| Búsquedas por radio en 3 s o menos (meta ≥ 90 %) | Aprobada | 50/50 (100 %); mediana 303 ms, p95 471 ms, máx 1133 ms; 0 errores; 95 reportes por búsqueda en promedio |

## 7. Estabilidad

| Prueba | Resultado | Detalle |
|---|---|---|
| Operaciones con error (meta ≤ 5 %) | Aprobada | 0 de 138 (0.0 %) |

## Observaciones

- **Caché del CDN de Storage.** Las fotos se sirven desde `storage/v1/object/authenticated`, y el CDN de Supabase guarda una copia privada por usuario. Si un reporte se oculta, quien ya había visto la foto puede recibirla desde esa copia por un tiempo; cualquier otra cuenta recibe un rechazo (se verificó con una cuenta nueva y sin sesión). No hay filtración entre usuarios.
- **Rendimiento.** Los tiempos se midieron desde el cliente (red incluida), con 500 reportes activos repartidos en un radio de 4,5 km del centro de San Fernando y radios de búsqueda entre 500 m y 5 km, con y sin filtros de especie y tipo.
- **Concurrencia.** Cada prueba lanza las operaciones en hilos sincronizados con una barrera para que lleguen al servidor al mismo tiempo. El bloqueo por especie (`pg_advisory_xact_lock`), las restricciones `UNIQUE` y los `SELECT … FOR UPDATE` en orden de id evitaron todos los duplicados.
- **Reportes ajenos.** PostgREST responde 204 a un `PATCH` o `DELETE` filtrado por id aunque RLS no deje ninguna fila visible. Por eso las pruebas de modificar y borrar un reporte ajeno comparan el reporte antes y después del intento: en ambos casos quedó sin cambios.
- **Reportes ocultos.** La prueba de aceptación PA-35 detectó que un reporte ocultado por moderación seguía visible para quien tenía una coincidencia con él. La migración `20261204000008_ocultos_no_visibles.sql` lo corrige; ver `resultados_pruebas_aceptacion.md`.
- **Privilegios de las Edge Functions.** Durante la prueba manual se detectó que el rol `service_role` no tenía permisos de lectura y escritura sobre las tablas, por lo que la función de notificaciones fallaba. La migración `20261204000007_privilegios_funciones.sql` otorga solo los permisos que la función necesita.

## Cómo ejecutarlas

Requisitos: Python 3.11 o superior y `pip install requests`.

```bash
cd pruebas/backend
python pruebas_backend.py              # crea datos de prueba, ejecuta todo y limpia
python pruebas_backend.py --conservar  # deja los datos para revisarlos en el panel
python sembrar_hallazgo.py             # publica un hallazgo de prueba para ver una coincidencia en la app
```

Las credenciales no están en el repositorio. El script las lee de las variables `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `SUPABASE_SECRET_KEY` y `SUPABASE_ACCESS_TOKEN`, o del archivo indicado en `ENTREPATITAS_CREDENCIALES` (por defecto `../Credenciales/Supabase.md`, junto a la carpeta del repositorio). El secreto del webhook se lee de `webhook.properties` en esa misma carpeta. Las cuentas de prueba usan el dominio `pruebas.entrepatitas.cl` y se eliminan al terminar, junto con sus reportes y fotos.
