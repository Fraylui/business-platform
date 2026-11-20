# Cómo continuar

Actualizado el 2026-11-20, al pausar la sesión.

## Dónde quedó el trabajo (2026-11-20, al pausar)

- **Versión estable:** `main` está en `v0.12.1`.
- **Rama abierta:** `design-2027-b`, la segunda parte del pase de diseño 2027. Todo está guardado en git, y los hallazgos de su revisión de código ya están corregidos.
- **Para cerrarla como `v0.12.2`:**
  1. Correr `quality.cmd` completo. Se cortó dos veces por falta de memoria; cerrar Edge antes.
  2. Levantar los servidores y correr los 18 recorridos.
  3. Correr `node e2e/speed.mjs`.
  4. Agregar al `CHANGELOG.md` la entrada 0.12.2, subir la versión en `pom.xml` y `package.json`, avanzar `main` y marcar `v0.12.2`.
- **Nada está publicado.** Git es solo local.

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

1. **Cerrar `v0.12.2`:** el resto del pase de diseño, con los pasos de arriba.
2. **Dos ajustes de escala** (`docs/notes/scale-plan.md`): liberar los recursos de los negocios sin actividad y migrar en paralelo.
3. **Loop "perder menos plata"** (todos los negocios): toma de inventario, mermas, margen con precio sugerido, reposición sugerida y exportar todos sus datos. En el mismo loop, para boutiques, la cuadrícula de talla por color y las etiquetas.
4. **Base de plataforma** (`docs/loops/13-platform-foundation.md`): eventos, reglas automáticas, campos propios, API y webhooks, y tiempo real.
5. Facturación electrónica SUNAT (extra pagado).
6. Citas y agenda.
7. Mayoristas.
8. Comida.
9. Traspasos y fidelización.
10. Panel interno.
11. Producción segura, con PgBouncer, prueba de carga con 1 000 negocios y simulacro de recuperación.
12. Piloto con 5 negocios de Huamanga durante 30 días.

**Decisiones pendientes del dueño:**
- Precios finales, al lanzar el piloto.
- Si habrá plan gratis y con qué límites.
- El proveedor de facturación electrónica que se revenderá.
- Confirmar el orden de los puntos 3 a 9.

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
