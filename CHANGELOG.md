# Change log

Todos los cambios relevantes de la app se documentan aquí.
El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y las versiones siguen [SemVer](https://semver.org/lang/es/).
Las fechas de 1.5.x son las del commit que subió la versión.

## [Sin publicar]

### Corregido
- La dirección de un punto elegido en el mapa ya no se intenta escribir en la pantalla de búsqueda después de que esta se destruye.

## [1.5.5] - 2026-11-26

### Corregido
- La búsqueda en "Todas las rutas" ya no distingue entre mayúsculas y minúsculas.
- La búsqueda en "Todas las rutas" ya no distingue acentos: "mexico" encuentra "Cuba - México".
- La búsqueda de rutas ya no se cierra inesperadamente cuando una ruta cercana no tiene una parada adecuada para subir o bajar; esa ruta se omite y, si no queda ninguna, se muestra el mensaje de "sin resultados".
- Después de mantener presionado el mapa para borrar los marcadores y las rutas dibujadas, las rutas de "Todas las rutas" y de los resultados de búsqueda se muestran sin marcar y se pueden volver a dibujar.

### Interno
- Base del repositorio: CI con GitHub Actions, ktlint, detekt y Android Lint, guía de contribución, plantillas de PR e issues, y Dependabot. Sin cambios visibles para el usuario.

## [1.5.4] - 2026-10-19
### Eliminado
- Opción de donación en Configuración.

## [1.5.3] - 2026-09-30
### Corregido
- Cierre inesperado de Places y fragmentos duplicados al restaurar la pantalla principal.

## [1.5.2] - 2026-09-15
### Corregido
- Error (NPE) del botón de configuración cuando se niega el permiso de ubicación.
- El botón de configuración saltaba a la esquina superior izquierda después de conceder el permiso.

## [1.5.1] - 2026-09-06
- Refactorización de arquitectura a MVVM y adición de Hilt.
- Actualización de SDK (targetSDK 35) y dependencias.
- Implementación de interfaz Edge-to-Edge.
- Correcciones de bugs y mejoras de estabilidad.

## [1.5.0] - 2025-03-08
- Se actualiza el targetSDK a 34.
- Se resuelve issue con el diálogo de permiso de ubicación.

## [1.2.0-beta]
- TopMargin de GoogleMapsCompass modificado.

## [1.1.0-beta] - 2020-04-01
- Links para Política de Privacidad y Código Fuente agregados.
- Nombre de versión agregado en Configuración.

## [1.0.1-beta] - 2020-03-28
- Cambio en el almacenamiento del API key.

## [1.0.0-beta] - 2020-03-19
- Versión inicial.
