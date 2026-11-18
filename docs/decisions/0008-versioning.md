# 0008: versiones del proyecto

## Decisión

El proyecto usa Versionado Semántico con el formato `MAYOR.MENOR.CORRECCIÓN`. El frontend y el backend comparten siempre el mismo número.

| Parte | Cuándo sube | Ejemplo |
|---|---|---|
| **MAYOR** | Cambio que rompe lo existente. Pasa a 1 cuando el sistema esté listo para clientes reales | `1.0.0` |
| **MENOR** | Se cierra un loop o se agrega una función | `0.5.0` es el Loop 5 |
| **CORRECCIÓN** | Se corrige un error sin agregar funciones | `0.4.1` |

## Cómo se guarda una versión

1. El trabajo se hace en una rama, con commits pequeños.
2. Se ejecuta `quality.cmd` y debe pasar completo.
3. Se actualiza el número en `frontend/package.json` y `backend/pom.xml`.
4. Se pasa lo pendiente de `CHANGELOG.md` a la nueva versión.
5. La rama se une a `main`.
6. Se crea en `main` una etiqueta anotada, por ejemplo `v0.5.0`.

Una etiqueta publicada nunca se mueve ni se reutiliza. Si una versión tiene un error, se corrige en una versión nueva.

## Motivo

Permite saber qué contiene cada versión, volver a cualquier punto y comparar dos versiones. Git sigue siendo solo local hasta que exista una orden expresa de publicar.

## Versiones anteriores

Las etiquetas `v0.1.0` a `v0.4.0` se crearon después, sobre los commits donde terminó cada etapa. `v0.3.0` y `v0.4.0` no compilan desde una copia limpia. La primera versión completa es `v0.4.1`.
