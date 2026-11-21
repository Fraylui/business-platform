# Cómo continuar

Actualizado el 2026-11-20, al pausar la sesión.

## Dónde quedó el trabajo (2026-11-20, al apagar)

- **Versión estable:** `main` está en `v0.13.0` (perder menos plata y ajustes de escala).
- **Rama abierta:** `boutiques` (Loop 14, plan en `docs/loops/14-boutiques.md`). Hecho y probado: la pieza 1 en el servidor (ejes de variante, Talla y Color, con su nombre armado solo; detalle y catálogo de venta los llevan).
- **Falta en el Loop 14:**
  1. Formulario del producto: escribir tallas y colores y generar las combinaciones.
  2. Cuadrícula de stock por talla y color en la ficha.
  3. Mostrador: elegir talla y color de un toque.
  4. Etiquetas con precio y código de barras (generar el código si no tiene).
  5. Revisión de código y de seguridad, `quality.cmd`, recorridos y cerrar `v0.14.0`.
- **Nada está publicado.** Git es solo local.
- **Pruebas:** en cada cambio, solo las del módulo tocado; `quality.cmd` y los recorridos, una vez por versión. Cerrar Edge antes.

## Lo conversado el 2026-11-20 (decisiones y pedidos del dueño)

- **Visión:** no un "simple sistema web", sino infraestructura para que la MYPE opere, crezca y se transforme. Cinco niveles: gestión, integración, adaptabilidad, inteligencia y ecosistema. Primero una plataforma central muy bien hecha. Se evitan tres errores: muchos productos sin arquitectura común, querer todo SAP, Salesforce y Shopify de entrada, e innovación de vitrina. Ver `docs/vision.md` y `docs/notes/platform-benchmark.md`.
- **El negocio usa solo lo que necesita:** cada necesidad es una función que se enciende por negocio y se puede cobrar aparte. Mapa por familia de negocio en `docs/notes/needs-map.md`; problemas reales de las MYPE en `docs/notes/mype-needs-research.md`.
- **Boutiques** (ropa, zapatillas, lencería): cuadrícula de talla por color, etiquetas, fotos y catálogo para compartir por WhatsApp. Ver `docs/notes/boutique-research.md`.
- **Precio según su plata y su modelo de negocio:** plan de entrada gratis o casi gratis, rubros adicionales, módulos sueltos, pausa en temporada baja, subir o bajar el mismo día. Ver `docs/notes/pricing-strategy.md`. Los montos se fijan al lanzar el piloto.
- **Muchos negocios a la vez:** ver `docs/notes/scale-plan.md`.
- **Diseño "a la altura de 2027", nada de aspecto ni código de IA:** identidad propia del mostrador, piezas comunes en vez de copias, esqueletos de carga y comparaciones honestas. Las reglas están en `.interface-design/system.md`. Velocidad medida en un celular modesto: todas las pantallas por debajo de 2,5 s.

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

1. **Boutiques:** cuadrícula de talla por color y etiquetas (`docs/notes/boutique-research.md`).
2. **Base de plataforma** (`docs/loops/15-platform-foundation.md`): eventos, reglas automáticas, campos propios, API y webhooks, y tiempo real.
3. Facturación electrónica SUNAT (extra pagado).
4. Citas y agenda.
5. Mayoristas.
6. Comida.
7. Traspasos y fidelización.
8. Panel interno.
9. Producción segura, con PgBouncer, prueba de carga con 1 000 negocios y simulacro de recuperación.
10. Piloto con 5 negocios de Huamanga durante 30 días.

**Decisiones pendientes del dueño:**
- Precios finales, al lanzar el piloto.
- Si habrá plan gratis y con qué límites.
- El proveedor de facturación electrónica que se revenderá.
- Confirmar el orden de los puntos 1 a 7.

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
