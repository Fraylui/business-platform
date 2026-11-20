# Plan para atender a muchos negocios

Fecha: 2026-11-20. Pedido del dueño del proyecto: el servicio será para muchos negocios y emprendimientos a la vez.

## Cómo está hecho hoy

- **Una base de datos por negocio,** con sus propias credenciales cifradas. Es la decisión de arquitectura aprobada: aísla los datos, permite mover o restaurar a un cliente sin tocar a los demás y cumple mejor la Ley 29733.
- **Un grupo de conexiones por negocio,** de hasta 2 conexiones, que suelta las que no usa a los 2 minutos. Desde el 2026-11-20, un negocio que lleva 15 minutos sin uso cierra su grupo entero (conexiones y hilo de mantenimiento) y lo reabre al siguiente pedido. Nunca se cierra un grupo con una conexión en uso.
- **Al actualizar,** las migraciones se aplican en paralelo, de a 4 negocios a la vez (`platform.tenancy.migration-threads`), y una falla no frena a los demás.

## Lo que pasa con miles de negocios

| # | Límite | Cuándo se nota | Solución |
|---|---|---|---|
| 1 | Cada negocio abierto deja vivo su grupo de conexiones y un hilo de mantenimiento, aunque no venda hace días | Con unos pocos miles de negocios abiertos desde el último reinicio | **Cerrar el grupo de un negocio inactivo** (por ejemplo, tras 15 minutos sin uso) y llevar un tope de grupos abiertos |
| 2 | PostgreSQL acepta cientos de conexiones, no miles | Cuando más de unos 200 negocios venden al mismo tiempo | **PgBouncer** en modo transacción delante de PostgreSQL: miles de negocios comparten pocas conexiones reales |
| 3 | Las migraciones van una tras otra al actualizar | Con miles de bases, una actualización tarda horas | **Migrar en paralelo** con un tope, y además **al abrir** un negocio si quedó atrasado |
| 4 | Un solo servidor de base de datos | Por memoria y disco, con varios miles de bases | **Grupos de servidores:** el registro central ya guarda en qué servidor vive cada negocio; se agregan servidores y se mueven negocios sin cambiar código |
| 5 | Un plan gratis crea una base que cuesta aunque no se use | Desde el plan gratis | **Archivar** las bases de cuentas inactivas: se guardan comprimidas y se restauran al volver |

## Cómo se comprueba

- **Prueba de carga:** simular 1 000 negocios registrados y 200 vendiendo a la vez, con el 95 % de las respuestas por debajo de 300 ms.
- **Prueba de actualización:** migrar 1 000 bases en paralelo en menos de 10 minutos.
- **Monitoreo:** conexiones abiertas, grupos activos, tiempo por migración y negocios atrasados.

## Cuándo

- **Los puntos 1 y 3** quedaron hechos el 2026-11-20. Falta migrar "al abrir" un negocio atrasado; va con la puesta en producción.
- **Los puntos 2, 4 y 5 y la prueba de carga** van en el loop de puesta en producción, antes del piloto.
