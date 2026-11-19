# Cómo continuar

Actualizado el 2026-11-19.

## Dónde quedó el trabajo

- **Rama de trabajo:** ninguna abierta. El Loop 7 se unió a `main`.
- **Versión estable:** `main` está en `v0.7.0`.
- **Últimos loops cerrados:** Loop 5 (venta, cobro y caja) como `v0.5.0`, Loop 6 (fiado y clientes) como `v0.6.0` y Loop 7 (compras y proveedores) como `v0.7.0`, todos el 2026-11-19.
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
3. **Loop 8, devoluciones y separados:** rama `loop-8-returns-and-layaway`, plan en `docs/loops/08-returns-and-layaway.md`, decisiones tomadas el 2026-11-19. Listas la entrega 1 (anulaciones y devoluciones en el servidor) y la 2 (pantalla desde Ventas, recorrido returns-journey). Lista la entrega 3 (separados en el servidor: reservar, abonar, entregar, cancelar). Lista la entrega 4 (pantalla de separados: Separar desde el mostrador, /separados, abonar, entregar, cancelar; recorrido layaways-journey). Sigue la entrega 5: cierre con recorrido completo, revisión de seguridad, quality.cmd y versión v0.8.0.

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
