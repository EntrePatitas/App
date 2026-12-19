# Resultados de las pruebas de aceptación

Ejecución: 2026-12-12 15:19 UTC, contra el proyecto de Supabase de EntrePatitas. Cada caso reproduce, con las mismas llamadas que hace la aplicación, un criterio de aceptación de las historias de usuario y requerimientos del Informe 2. Las cuentas y los datos se crean al inicio y se eliminan al terminar.

**Resultado: 36 de 36 casos aprobados.** El caso PA-23 se verifica en dos pasos (PA-23a y PA-23).

Script: `pruebas/backend/pruebas_aceptacion.py`.

| Caso | Req. | Prueba | Esperado | Obtenido | Resultado |
|---|---|---|---|---|---|
| PA-01 | RF-01 | Registrarse con correo y contraseña | Cuenta y perfil creados | HTTP 200; perfil con rol USUARIO | Aprobada |
| PA-02 | RF-01 | Registrar un correo que ya existe | Registro rechazado | HTTP 422 (user_already_exists) | Aprobada |
| PA-03 | RF-01 | Iniciar sesión con una contraseña incorrecta | Acceso denegado | HTTP 400 | Aprobada |
| PA-04 | RF-04 | Publicar una pérdida sin color | Publicación rechazada | rechazada: DATOS_OBLIGATORIOS | Aprobada |
| PA-05 | RF-04 | Publicar una pérdida con 4 fotos | Publicación rechazada | rechazada: DEMASIADAS_FOTOS | Aprobada |
| PA-06 | RF-05 | Publicar un hallazgo sin foto | Publicación rechazada | rechazada: FOTO_OBLIGATORIA | Aprobada |
| PA-07 | RNF-08 | Ubicar una pérdida en Santiago (fuera del área de servicio) | Publicación rechazada | rechazada: FUERA_DEL_AREA | Aprobada |
| PA-08 | RF-04 | Publicar una pérdida con fecha futura | Publicación rechazada | rechazada: FECHA_FUTURA | Aprobada |
| PA-09 | RF-04 | Publicar una pérdida completa con 3 fotos | Reporte ACTIVO por 30 días con 3 fotos | ACTIVO, caduca en 30 días, 3 fotos | Aprobada |
| PA-10 | RF-06 | Editar un reporte propio | Cambios guardados | color 2, tamaño 3, nombre Toby | Aprobada |
| PA-11 | RF-06 | Eliminar un reporte propio | El reporte deja de existir | eliminado | Aprobada |
| PA-12 | RF-11 | Ver reportes dentro de un radio de 1 km | Aparece el reporte a 400 m y no el de 3 km | a 400 m: True; a 3 km: False; 229 ms | Aprobada |
| PA-13 | RF-09 | Un reporte reencontrado no aparece en el mapa | Excluido de la búsqueda | excluido | Aprobada |
| PA-14 | RF-12 | Buscar «marrón» y «café» | Ambas búsquedas se interpretan como el mismo color | marrón → color 6; café → color 6 | Aprobada |
| PA-15 | RF-12 | Filtrar por color café | Todos los resultados son café; no aparece el gris | 1 resultados, colores [6] | Aprobada |
| PA-16 | RNF-01 | Ver el mapa sin iniciar sesión | Acceso rechazado | HTTP 401 | Aprobada |
| PA-17 | RF-13 | Revisar coincidencias antes de publicar un hallazgo | Muestra la pérdida con puntaje ≥ 70 sin guardar coincidencias | puntaje 94.56; coincidencias guardadas: 0 | Aprobada |
| PA-18 | RF-14 | Notificar la coincidencia a las partes | Coincidencia propuesta y marcada como notificada | puntaje 94.56; coincidencia a 0.3 s y aviso a 0.6 s de publicar (publicación 0.8 s) | Aprobada |
| PA-19 | RF-19 | El chat no existe antes de confirmar | Sin conversación hasta la confirmación | sin conversación; coincidencia visible para el dueño | Aprobada |
| PA-20 | RF-19 | Confirmar una coincidencia con un hallazgo con responsable | Se crea la conversación | conversación fdee9feb… | Aprobada |
| PA-21 | RF-15 | Conversar por chat privado | Ambos leen los mensajes; un tercero no | participante lee 2; tercero lee 0 | Aprobada |
| PA-22 | RNF-02 | No se almacenan números telefónicos | Ninguna columna de teléfono | 0 columnas de teléfono o celular | Aprobada |
| PA-23a | RF-09 | El dueño marca la entrega | Espera la confirmación de quien la encontró | respuesta ESPERANDO; hallazgo ACTIVO | Aprobada |
| PA-23 | RF-09 | Quien la encontró confirma la entrega | Cierra ambos reportes y el chat, y descarta las demás coincidencias | pérdida REENCONTRADO, hallazgo REENCONTRADO, otra coincidencia DESCARTADA, chat cerrado True | Aprobada |
| PA-24 | RF-16 | Ver un reporte cerrado en «Mis reportes» | El autor lo ve con su estado | REENCONTRADO | Aprobada |
| PA-25 | RF-14 | Quien solo vio al animal no recibe la coincidencia | No la ve hasta una solicitud de contacto | no la ve | Aprobada |
| PA-26 | RF-19 | Confirmar un avistamiento | Se confirma sin crear chat | sin conversación | Aprobada |
| PA-27 | RF-19 | Aceptar la solicitud de contacto | Se crea la conversación | conversación creada | Aprobada |
| PA-28 | RF-19 | Rechazar la solicitud de contacto | No se abre el chat | sin conversación | Aprobada |
| PA-29 | RF-09 | Caducar un reporte con más de 30 días | Estado CADUCADO | estado CADUCADO | Aprobada |
| PA-30 | RF-09 | Renovar un reporte caducado | Vuelve a ACTIVO por 30 días | estado ACTIVO, vence en 30 días | Aprobada |
| PA-31 | RF-10 | Denunciar una publicación | Denuncia PENDIENTE con su motivo | ESTAFA, PENDIENTE | Aprobada |
| PA-32 | RF-10 | Denunciar dos veces el mismo reporte | Segunda denuncia rechazada | rechazada: duplicate key value violates unique constraint "denuncia_reporte_id_denunciante_id_key" | Aprobada |
| PA-33 | RF-18 | Aceptar una denuncia y suspender la cuenta por 7 días | Reporte oculto, denuncia registrada con revisor y cuenta suspendida | reporte OCULTO, denuncia ACEPTADA (SUSPENDER), suspendida True | Aprobada |
| PA-34 | RF-18 | Una cuenta suspendida intenta publicar | Operación rechazada | rechazada: new row violates row-level security policy | Aprobada |
| PA-35 | RF-18 | Un reporte oculto no se muestra a otros usuarios | No visible | no visible | Aprobada |
| PA-36 | RF-17 | Eliminar la cuenta desde la aplicación | Cuenta, reportes y fotos eliminados; no se puede volver a entrar | HTTP 200; quedan 0 reportes, 0 fotos, 0 cuentas; nuevo inicio de sesión rechazado: True | Aprobada |

## Tiempo de la coincidencia (RF-14)

Publicar el hallazgo tardó 0.83 s (subida de la foto y RPC). La coincidencia quedó registrada 0.29 s después y el webhook marcó la notificación como enviada 0.59 s después de publicar.

## Error encontrado y corregido

- **PA-35, primera ejecución (35/36).** Un reporte ocultado por un ADMIN seguía visible para quien tenía una coincidencia con él, porque la regla que permite revisar reportes cerrados de una coincidencia (por ejemplo, tras un reencuentro) no excluía el estado `OCULTO`. La migración `20261204000008_ocultos_no_visibles.sql` agrega esa condición en `puede_ver_reporte`, en la política `reporte_lectura` y en la vista `reporte_visible`. La segunda ejecución aprobó los 36 casos.
- **Prueba QA (12 de diciembre).** La entrega ahora la confirman ambas partes (migración `20261212000009_ajustes_qa.sql`): PA-23a verifica que quien marca primero queda esperando y PA-23 que, al confirmar la otra parte, se cierran ambos reportes y el chat.

## Fuera de esta prueba

- **RF-02, inicio de sesión con Google:** requiere una cuenta de Google real y se verifica a mano en el teléfono.
- **Interfaz:** la navegación, las sugerencias de ML Kit, el mapa y las notificaciones se verificaron a mano en un emulador Pixel 10a con Android 17.

## Cómo ejecutarlas

```bash
cd pruebas/backend
python pruebas_aceptacion.py              # crea las cuentas, ejecuta los 36 casos y limpia
python pruebas_aceptacion.py --conservar  # deja los datos para revisarlos
```

Usa las mismas credenciales que `pruebas_backend.py` (ver `resultados_pruebas_backend.md`).
