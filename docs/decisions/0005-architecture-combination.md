# 0005. Combinación de arquitecturas

**Estado:** aceptada · 2026-11-18 · aprobada por el usuario

## Contexto

La plataforma debe ser fácil de mantener, resistir fallas sin afectar a los demás negocios y crecer a largo plazo con un equipo pequeño.

## Decisión

| Nivel | Arquitectura |
|---|---|
| **Sistema** | Monolito modular con límites verificados por Spring Modulith |
| **Módulos de negocio** | Hexagonal con DDD pragmático: `domain`, `application`, `adapter/in`, `adapter/out` |
| **Dinero y stock** | Movimientos que no se borran |
| **Reportes** | CQRS ligero |
| **Avisos** | Eventos internos con Outbox |
| **Datos** | Base central y una base de datos por negocio |
| **API** | REST con contrato OpenAPI |
| **Frontend** | Next.js, organización por funcionalidad, sistema de diseño y venta sin internet |
| **Infraestructura** | Panel central separado, publicación gradual y grupos de clientes al crecer |

## Reglas verificadas en cada compilación

- `domain` no depende de frameworks ni de la base de datos.
- `application` usa puertos y no toca SQL ni la web.
- Los adaptadores de entrada no llegan a los de salida.
- Un módulo no entra a las partes internas de otro.

`tenancy`, `audit`, `security` y `onboarding` son módulos técnicos o de coordinación: no contienen reglas de negocio propias, así que no usan las cuatro capas.

## Protección de cada petición

| Pieza | Qué hace |
|---|---|
| **Código de rastreo** | Une los registros, la respuesta y el error que reporta el usuario |
| **Límite de peticiones** | 20 por minuto en rutas públicas y 600 en el resto, por dirección |
| **Clave de idempotencia** | Evita repetir una operación si se reintenta |

El límite vive en la memoria de cada servidor. Cuando existan varias copias de la aplicación, se moverá a un almacén compartido.

## Consecuencias

- Las reglas se prueban sin base de datos y sobreviven a cambios de tecnología.
- Agregar un módulo sigue siempre la misma estructura.
- Un módulo se podrá separar como servicio solo cuando las mediciones lo justifiquen.
- Microservicios, Kafka y Kubernetes quedan fuera hasta que exista una necesidad demostrada.
