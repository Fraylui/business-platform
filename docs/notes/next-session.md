# Cómo continuar

Actualizado el 2026-11-20.

## Dónde quedó el trabajo

- **Rama de trabajo:** ninguna abierta. El Loop 12 (arranque rápido) se unió a `main` el 2026-11-20.
- **Versión estable:** `main` está en `v0.12.1` (primera parte del pase de diseño 2027).
- **Últimos loops cerrados:** Loop 5 (venta, cobro y caja) como `v0.5.0`, Loop 6 (fiado y clientes) como `v0.6.0` Loop 7 (compras y proveedores) como `v0.7.0` Loop 8 (devoluciones y separados) como `v0.8.0` y Loop 9 (servicios, comisiones y órdenes de trabajo) como `v0.9.0`, todos el 2026-11-19.
- **Nada está publicado.** Git es solo local.

## Terminado en el Loop 5

- Venta en el servidor para todos los tipos de producto.
- Caja en cuatro modos, efectivo del día, gastos y conteo en el servidor.
- Confirmación posterior de Yape y Plin.
- Catálogo de venta, marcas, moto compatible y alternativos en el servidor.
- Pantalla de venta real en celular y computadora, con cobro y ticket para imprimir o compartir.
- Bloqueo de medicamentos controlados: marca en la ficha, rechazo en el servidor y nunca sugeridos como alternativos.
- Pantalla Ventas en `/ventas`: resumen del día, ventas de hasta S/ 5, ganancia sin productos varios, reimpresión y lista por regularizar.
- Los 7 recorridos en navegador pasan, incluido el de recuperación de cuenta (necesita `BACKEND_LOG` con el registro de `backend/local.cmd`).
- Ajustes de venta en Caja: vender sin stock y medio de pago marcado.
- Pantalla de caja en `/caja`: los cuatro modos, efectivo del día, abrir, cerrar, ingresos, retiros, conteo y pagos por confirmar.
- Alternativos elegidos desde la ficha del producto, hasta 5 por producto.
- Producto varios, con función propia (`MISC_ITEMS`), permiso propio (`SALES_MISC_ITEM`) y lista "Por registrar" en Productos.

## Siguiente trabajo, en este orden

1. **Probar el Loop 5 con personas:** 5 negocios reales de Huamanga y una ticketera real.
2. **Probar el fiado con personas:** cuánto se fía y cuánto se pierde en las bodegas de Huamanga (no hay cifras públicas).
3. **Probar devoluciones y separados con personas:** qué hacen hoy con el adelanto de un separado que nadie recoge (validarlo con un abogado) y cómo tratan el ticket en una devolución (validarlo con un contador).
4. **Rediseño en curso en la rama `redesign` (2026-11-19):**
   - Dirección "Precisión" con identidad de mostrador; reglas en `.interface-design/system.md`.
   - Hecho:
     - marco nuevo (menú con el ticket del día, Ctrl + K, avisos y tema);
     - color por negocio en Ajustes;
     - Ventas;
     - Reportes con gráficos interactivos;
     - tablas ordenables en Productos y Clientes (orden y filtro en el servidor).
   - Hecho también: Caja, mostrador, Compras, Separados, Órdenes, Comisiones, Equipo y Cuenta.
   - Hecho el 2026-11-20:
     - revisión de código del rediseño con sus correcciones (la importante: la búsqueda de clientes había perdido su permiso);
     - inicio por rol en `/inicio`;
     - pantallas de ingreso y registro con la marca, que sale de `NEXT_PUBLIC_PLATFORM_NAME`;
     - revisión de seguridad del rediseño, sin hallazgos nuevos.
   - Pendiente menor: el contrato OpenAPI no marca los campos que pueden venir vacíos (por ejemplo, `DaySales.summary` para quien no ve dinero).
   - Pendiente para después: que cada negocio ordene los bloques del inicio.
   - Loop 10 cerrado con la pantalla de avisos; todo unido a `main` como `v0.10.0`.
   - Cuenta de prueba local: celular 987654321, contraseña "mi negocio de prueba". Se recrea con `LOOK_PHONE=987654321 LOOK_PASSWORD="mi negocio de prueba" node frontend/e2e/look.mjs demo -`.
5. **Pendiente opcional del Loop 8:** si el usuario lo quiere, que los abonos de separados por Yape o Plin pasen por "pagos por confirmar" como las ventas y el fiado.

## Cuidado con la memoria de la laptop

Al cerrar `backend\local.cmd` o una prueba cortada, su base de datos interna (`postgres.exe` en `embedded-pg`) puede quedar encendida. Antes de correr `quality.cmd`, revisar que no queden bases huérfanas sin un Java vivo y cerrarlas por su número de proceso.

## Se define al lanzar la prueba piloto

Decidido por el usuario el 2026-11-18. No volver a preguntarlo antes del piloto.

- Precios y límites de los planes.
- Cuánto necesitan ganar al mes y la meta de clientes.

## Pendiente antes de vender facturación electrónica

- Cotizarla como revendedor.

## Validaciones pendientes

- Probar con 5 negocios reales de Huamanga.
- Probar con una ticketera real.
- Revisión de un contador, de un químico farmacéutico y legal de la Ley 29733.

## Al volver

1. Abrir el proyecto y escribir "continua".
2. Leer este archivo, `project-summary.md` y `docs/loops/05-sales-payment-and-cash.md`.
3. Revisar la conversación completa en `docs/notes/conversations/` si hace falta.
4. La laptop tiene 8 GB de RAM: correr una sola revisión a la vez y cerrar los servidores de prueba al terminar.
