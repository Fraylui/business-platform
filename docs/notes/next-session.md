# Cómo continuar

Actualizado el 2026-12-15, al cerrar `v0.26.0`.

## Dónde quedó el trabajo (2026-12-15, `v0.26.0` cerrada)

- **`v0.26.0`: pendientes del Loop 23**, en `main` y en GitHub:
  - Cancelar una cuenta abierta por error, sin platos.
  - Un plato anulado ya cocinado sale del stock como pérdida y aparece en Pérdidas.
  - El costo del menú del día suma el de sus opciones (Márgenes).
  - Un plato con receta no recibe stock.
- **Pruebas:** GitHub en verde con 603 pruebas del servidor. Recorrido `food-journey.mjs`: 20 de 20.
- **Queda del Loop 23:** el precio mayorista en las mesas (casi no pasa) y que devolver un menú reponga sus opciones.
- **Siguiente:** comida segunda parte (delivery, carta con QR o WhatsApp, propinas, cuenta en partes iguales, reservas) o agenda segunda parte.

## Dónde quedó el trabajo (2026-12-15, `v0.25.0` cerrada)

- **`v0.25.0` (Loop 23, Comida) cerrada en `main` el 2026-12-15.** Pruebas en GitHub en verde: 601 del servidor y 191 del frontend, cobertura sobre los mínimos (90 % de líneas y 75 % de ramas), SpotBugs limpio y sin vulnerabilidades. Revisión de seguridad del loop sin hallazgos.
- **El repositorio es público** en https://github.com/Fraylui/business-platform, sin firma de IA en los commits.
- **Pruebas en GitHub:** `.github/workflows/quality.yml` corre lo mismo que `quality.cmd` en cada push. Ya no hace falta correr la suite completa en la laptop: basta subir la rama y mirar `gh run list`.
- La prueba `BusinessSchemaUpgradeTests` fallaba a veces porque otra tarea en segundo plano tenía una conexión del negocio en uso; ahora reintenta el cierre unos segundos.
- **Siguiente:** los pendientes del Loop 23 (abajo), comida segunda parte, o la segunda parte de la agenda.

## Dónde quedó el trabajo (2026-12-01, Loop 23 Comida)

- **Loop 23, Comida**, en la rama `loop-23-food`:
  - Diseño en `docs/loops/23-food.md`, plan en `docs/loops/23-food-plan.md`, decisiones en `docs/loops/23-food-decisions.md` y estudio en `docs/notes/food-research.md`.
  - Pruebas del servidor de cada tarea en verde.
  - Recorrido `food-journey.mjs`: 19 de 19.
- **Pendientes del loop** (en las decisiones):
  - Que los platos anulados ya cocinados aparezcan en Pérdidas.
  - Cancelar una cuenta vacía.
  - El precio mayorista en las mesas.
  - Que el costo del menú sume sus opciones.
  - Impedir comprar stock para un plato con receta.
- **Comida, segunda parte:** delivery, carta con QR o pedidos por WhatsApp, propinas, cuenta en partes iguales y reservas.
- **Validar en el piloto:**
  - Cómo dividen la cuenta.
  - Si usan ticketera en cocina.
  - Con el contador: quién califica para el IGV reducido.

## Dónde quedó el trabajo (2026-12-01, `v0.24.0` cerrada)

- **Loop 22, Traspasos entre sucursales**, en la rama `loop-22-transfers` (todavía no unida a `main`). Diseño en `docs/loops/22-transfers.md`, plan en `docs/loops/22-transfers-plan.md` y decisiones en `docs/loops/22-transfers-decisions.md`.
  - **Hecho:**
    - Sucursales y su cupo (Ajustes y `/panel`).
    - Enviar, recibir con diferencia, "Enviado y recibido" y cancelar.
    - Documento interno de traslado.
    - Stock por sucursal y "En camino" en la ficha.
    - Pérdidas en Reportes.
  - **Pruebas:** las del servidor y del frontend de cada tarea están en verde. El recorrido `transfers-journey.mjs` pasó 15 de 15.
  - **`v0.24.0` cerrada en `main` el 2026-12-01:** `quality.cmd` en verde, con 558 pruebas del servidor y 186 del frontend, sin vulnerabilidades, con 92.4 % de cobertura de líneas y 75.5 % de ramas.
- **Después:** la GRE electrónica (extra pagado) sobre los traspasos; comida; la segunda parte de la agenda.

## Dónde quedó el trabajo (2026-11-26, `v0.23.0` cerrada)

- **`v0.23.0` cerrada en `main`** (Loop 21, `docs/loops/21-wholesale.md`, plan en `docs/loops/21-wholesale-plan.md`):
  - Precio por cantidad, tipos de cliente, "¿Para quién?" en la caja (también sin internet), proformas que se convierten en venta y lo vendido por mayor en Reportes. Es el extra pagado `WHOLESALE`.
  - `quality.cmd` en verde: 516 pruebas del servidor y 178 del frontend, sin vulnerabilidades, con 92.3 % de cobertura de líneas y 75.5 % de ramas.
  - Recorrido `wholesale-journey.mjs`: 19 de 19.
- **Pendientes menores del loop:**
  - Convertir una proforma no exige poder vender en su sucursal de origen.
  - La lista de proformas recorta a 100 antes de filtrar por sucursal.
  - "Guardar como proforma" pierde en silencio un descuento hecho a mano.
- **Quedaron fuera del loop:** reparto y cobranza en ruta; apartar stock con una proforma.
- **Siguientes en la lista:** comida, traspasos con guía de remisión y la segunda parte de la agenda.

## Dónde quedó el trabajo (2026-11-22, `v0.22.0` cerrada)

- **`v0.22.0` cerrada en `main`** (Loop 20, `docs/loops/20-appointments.md`):
  - Agenda por profesional sin cruces, nueva cita con horas libres, recordatorio por WhatsApp, llegó, no vino o cancelada, cobro con comisiones y horario en Ajustes.
  - `quality.cmd` en verde: 457 pruebas del servidor y 150 del frontend, sin vulnerabilidades, con 92.5 % de cobertura de líneas y 75.8 % de ramas.
  - Recorrido `agenda-journey.mjs`: 9 de 9.
- **Siguiente parte de la agenda (pendiente):** adelanto por Yape al reservar, página pública de reservas, y días libres y horarios por profesional.
- **Siguientes en la lista:** mayoristas, comida y traspasos con guía de remisión.

## Dónde quedó el trabajo (2026-11-22, `v0.21.0` cerrada)

- **`v0.21.0` cerrada en `main`** (Loop 19, `docs/loops/19-compare-with-sunat.md`):
  - Comparar con SUNAT: el dueño sube la propuesta del SIRE y ve las diferencias con lo registrado (extra pagado `SUNAT_CHECK`).
  - Límite de 8 MB para toda petición.
  - `quality.cmd` en verde: 451 pruebas del servidor y 147 del frontend, sin vulnerabilidades, con 92.3 % de cobertura de líneas y 75.5 % de ramas.
- **Pendiente:** confirmar las posiciones de los campos con un archivo real del SIRE de un cliente piloto.
- **La cobertura de ramas está justa:** sumar pruebas en cada loop.
- **Siguientes en la lista:** citas y agenda, mayoristas, comida y traspasos con guía de remisión.

## Dónde quedó el trabajo (2026-11-22, `v0.20.0` cerrada)

- **`v0.20.0` cerrada en `main`** (Loop 18, `docs/loops/18-internal-panel.md`):
  - Panel interno en `/panel`, módulo `backoffice`: resumen, negocios, pagos a mano, extras, suspensión con retención y ajustes de la plataforma.
  - Aviso de cobro para el dueño.
  - `quality.cmd` en verde: 440 pruebas del servidor y 147 del frontend, sin vulnerabilidades, con 92.3 % de cobertura de líneas y 75.1 % de ramas.
  - Recorrido `panel-journey.mjs`: 12 de 12.
- **Para usar el panel en producción:** cuenta con verificación en dos pasos y su celular en `PLATFORM_OPERATORS`.
- **Sin pasarelas de pago** (decisión del 2026-11-22): la suscripción se cobra a mano desde el panel.
- **Siguientes en la lista** (al cerrar `v0.20.0`): archivo del SIRE, citas, mayoristas, comida y traspasos con guía de remisión.

## Dónde quedó el trabajo (2026-11-22, `v0.19.0` cerrada)

- **`v0.19.0` cerrada en `main`** (Loop 17, `docs/loops/17-your-month-with-sunat.md`):
  - Tu mes con SUNAT, en el módulo `taxmonth`: fecha de declaración según el cronograma oficial 2026, IGV y renta estimados por régimen, Nuevo RUS con sus topes, y aviso de compras en efectivo desde S/ 2 000.
  - Recordatorio al celular 3 días antes y el día que vence.
  - `quality.cmd` en verde: 432 pruebas del servidor y 145 del frontend, sin vulnerabilidades, con 92.3 % de cobertura de líneas y 75.5 % de ramas.
  - Recorrido `tax-month-journey.mjs`: 9 de 9.
- **Al publicarse el cronograma 2027:** agregar `backend/src/main/resources/tax-calendar/2027.json`, con el mismo formato que el de 2026.
- **Siguientes en la lista:** el archivo del SIRE (extra pagado), citas, mayoristas, comida, traspasos con guía de remisión y el panel interno.

## Dónde quedó el trabajo (2026-11-22, `v0.18.0` cerrada)

- **`v0.18.0` cerrada en `main`** (Loop 16b, `docs/loops/16b-invoicing-improvements.md`):
  - Factura a crédito con cuotas, aceptada por SUNAT beta.
  - Cliente de la lista en el comprobante, y datos del cliente según cada negocio.
  - Descarga del XML y de la constancia de SUNAT.
  - RUC completado desde el padrón de SUNAT, en el módulo `taxregistry`.
  - `quality.cmd` en verde: 422 pruebas del servidor y 142 del frontend, sin vulnerabilidades, con 92.4 % de cobertura de líneas y 75.4 % de ramas.
  - Recorrido `invoicing-journey.mjs`: 17 de 17.
- **Pendiente:** las detracciones esperan a que el contador confirme los códigos y la tasa del transporte (`docs/notes/ruc-registry-research.md`).
- **Producción:** el padrón ocupa de 1.5 a 2 GB en la base central y se recarga los domingos a las 03:00 (Lima). En la laptop y en las pruebas está apagado.

## Dónde quedó el trabajo (2026-11-22, `v0.17.0` cerrada)

- **`v0.17.0` cerrada en `main`** (era la rama `loop-16-electronic-invoicing`). `quality.cmd` en verde: 412 pruebas del servidor y 141 del frontend, sin vulnerabilidades, con 92.7 % de cobertura de líneas y 75.5 % de ramas. El recorrido `invoicing-journey.mjs` pasó 15 de 15. **Sigue el Loop 16b** (`docs/loops/16b-invoicing-improvements.md`), empezando por la factura a crédito con cuotas, que hoy no cumple la norma.
- **Qué es:** facturación electrónica 100 % propia, directo a SUNAT, sin PSE ni OSE (decisión del dueño, ADR 0010). Plan en `docs/loops/16-electronic-invoicing.md` y estudio en `docs/notes/einvoice-research.md`.
- **Hecho (2026-11-22):**
  - Entregas 1 y 2: el dominio, y el XML UBL 2.1 firmado.
  - Entrega 3, la emisión:
    - Perfil tributario con el régimen (sirve para el control interno de todos), y certificado y clave SOL cifrados.
    - Series por sucursal y numeración sin huecos, probada con 8 cobros a la vez.
    - La venta pide boleta o factura (`receipt` en `POST /sales`) y recibe el comprobante firmado con su QR.
    - El Nuevo RUS nunca emite facturas.
  - Entrega 4: envío directo a SUNAT por SOAP, con constancia, reintentos (1 min, 5 min, 30 min, 2 h y luego cada 6 h), avisos al dueño y la lista central `pending_work` para negocios que nadie abre. **SUNAT beta aceptó nuestra factura y nuestra nota de crédito (código 0)**; la prueba se repite con `-DsunatBeta=true -Dtest=SunatBetaCheck`. La caja solo emite tras pasar la prueba y activar producción.
- **Sigue:**
  - Entrega 5 hecha: resumen diario y notas de crédito al anular o devolver. Además: confirmar la identidad antes de cambiar el certificado o la clave SOL, avisos a los dueños y límite de pruebas con SUNAT. Sus pendientes están en el plan del Loop 16.
  - Entrega 6, en parte: Ajustes (régimen para todos y guía de 5 pasos solo con el extra), selector Ticket · Boleta · Factura en la caja y ticket electrónico con QR. **Falta:**
    - Marcar en la ficha del producto si es bolsa, exonerado o inafecto.
    - El estado de cada comprobante en la lista de Ventas.
  - Cierre: recorrido en navegador, `quality.cmd`, revisión de código y de seguridad, y `v0.17.0`.
- **Siguiente entrega corta, después de cerrar `v0.17.0`** (pregunta del dueño del 2026-11-22 sobre campos obligatorios del cliente):
  - **Tres niveles:**
    - Por ley, solo cuando corresponde: boleta de más de S/ 700 con documento y nombre; factura con RUC y razón social; fiado con nombre.
    - Por decisión del negocio: un ajuste en Clientes para exigir celular, documento o dirección. Los datos propios ya tienen "Obligatorio".
    - Opcional: todo lo demás.
  - **Cada dato se pide solo cuando hace falta.**
  - **Cliente conectado al comprobante:** buscarlo en Clientes al elegir Boleta o Factura, guardarlo si es nuevo y usar nombres y apellidos separados en la caja. Hoy se escribe a mano y con un solo campo "Nombre", lo que rompe `rule-separate-fields.md`.
  - **Cómo se ve** (acordado con el dueño): en Ajustes → Clientes, cada dato tiene un "cuándo": Nunca, Al fiar, Al facturar o Siempre.
    - **Solo control interno:** sin candado de "Por ley" y sin "Al facturar"; nada es obligatorio, salvo el nombre al fiar, para saber quién debe.
    - **Con facturación:** se suma el candado por ley y la opción "Al facturar", sin perder lo ya marcado.
  - **Después:** consultar el RUC o el DNI para completar los datos solos (falta investigar el servicio).
- **Pedidos del dueño:**
  - Control interno para todos; la facturación es un extra que se paga aparte y viene apagada.
  - Debe ser intuitivo: guía de 3 pasos y un selector Ticket · Boleta · Factura al cobrar.

## Dónde quedó el trabajo (2026-11-21, cierre de `v0.16.0`)

- **`v0.16.0` cerrada en `main`:** llaves de la API pública de solo lectura (productos sin costos, sucursales y ventas por día) en `/api/public/v1`, administradas en Ajustes. `quality.cmd` en verde (368 pruebas del servidor, 136 del frontend, sin vulnerabilidades) y `e2e/platform-journey.mjs` en verde (7 de 7).
- **`v0.15.0`** (base de plataforma): eventos, reglas automáticas, tiempo real, datos propios y webhooks.
- **Pendiente de la base de plataforma** (en `docs/loops/15-platform-foundation.md`): datos propios en tablas, filtros e importación; armador libre de reglas; canal en vivo con varias instancias; límite de antigüedad del historial de reglas y webhooks; llaves con escritura, si algún cliente lo pide.
- **Siguiente en la lista:** facturación electrónica SUNAT (extra pagado).
- **Dependencias del frontend:** el 2026-11-21 se reinstalaron con `pnpm install --frozen-lockfile --force` tras un borrado accidental; si algo raro aparece en `node_modules`, ese es el arreglo.
- **Sucursales (pedido del dueño el 2026-11-21):** el sistema ya tiene sucursales, cada una con su stock, caja y reportes. La ficha suma el stock de las sucursales que la persona puede ver. Falta: ver la cuadrícula de talla y color por sucursal y los traspasos entre sedes (punto 7 de la lista).
- **Librerías:** instalar JsBarcode necesitaba un permiso que no se dio; el codificador de barras se escribió en `frontend/src/domain/barcode.ts` con pruebas.
- **Pantalla:** el 2026-11-21, a pedido del dueño, se puso en "nunca" el apagado de pantalla y la suspensión. Antes eran 5 minutos con cargador y 3 con batería (`powercfg /change monitor-timeout-ac 5`, `monitor-timeout-dc 3`, `standby-timeout-ac 5`, `standby-timeout-dc 3` para volver).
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

1. **Boutiques:** terminado en `v0.14.0`. Sigue: cuadrícula por sucursal, fotos y catálogo para compartir.
2. **Base de plataforma** (`docs/loops/15-platform-foundation.md`): eventos, reglas automáticas, campos propios, API y webhooks, y tiempo real.
3. Facturación electrónica SUNAT (extra pagado).
4. Citas y agenda.
5. Mayoristas.
6. Comida.
7. Traspasos y fidelización.
   - El traspaso entre sucursales y el reparto usan un documento interno de traslado, como control interno para todos.
   - La guía de remisión electrónica (GRE) es un extra pagado, apagado por defecto, emitido desde el mismo traspaso.
   - Usa la misma base del Loop 16: certificado, firma y envío automático. SUNAT la recibe por otra API.
   - Lo pidió el dueño el 2026-11-22: "algunos no quieren facturación electrónica, solamente control interno".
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
