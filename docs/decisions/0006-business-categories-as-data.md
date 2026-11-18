# 0006. Los rubros son datos, no código

**Estado:** aceptada · 2026-11-18

## Contexto

La plataforma debe atender cada vez más tipos de negocio. Un negocio también puede combinar varios: una botica que vende juguetes o una barbería que vende productos. Programar cada rubro haría el sistema lento de crecer y difícil de mantener.

## Decisión

Se separan dos conceptos:

| Concepto | Qué es | Cómo se agrega |
|---|---|---|
| **Capacidad** | Algo que el sistema sabe hacer: vencimientos, tallas, series, servicios | Con código, una sola vez, y sirve para todos los rubros |
| **Rubro** | Una combinación de capacidades que sirve como punto de partida | Con un archivo, sin programar |

Reglas:

1. Cada rubro vive en un archivo: `backend/src/main/resources/business-categories/<codigo>.json`.
2. Un negocio puede elegir varios rubros y recibe la suma de sus capacidades.
3. El rubro nunca limita: cada negocio puede activar o desactivar cualquier capacidad.
4. Quien no encuentra su rubro lo escribe y puede registrarse igual.
5. Un archivo con errores detiene el arranque y las pruebas, y nombra el archivo; nunca llega a un cliente.

## Cómo agregar un rubro

Crear `backend/src/main/resources/business-categories/tienda-ejemplo.json`:

```json
{
  "code": "tienda-ejemplo",
  "group": "Comercio",
  "name": "Tienda de ejemplo",
  "keywords": ["palabras", "que", "usa", "la", "gente"],
  "capabilities": ["VARIANTS", "WARRANTY"]
}
```

El nombre del archivo debe coincidir con `code`. El formulario de registro lo muestra sin cambiar el frontend.

## Límites

- Publicar un rubro nuevo requiere una nueva versión del backend. Cuando exista el panel interno, los rubros podrán pasar a la base de datos sin cambiar el resto del sistema, porque se leen mediante un puerto.
- Restaurantes, hospedajes, canchas y transporte no se publican todavía: necesitan capacidades que aún no existen, como mesas, habitaciones y reservas.
