# Historial de versiones

Todos los cambios importantes del proyecto quedan registrados aquí.

El formato sigue [Keep a Changelog](https://keepachangelog.com/es-ES/1.1.0/) y los números siguen [Versionado Semántico](https://semver.org/lang/es/). Las reglas están en `docs/decisions/0008-versioning.md`.

## [Sin publicar]

## [0.26.0] - 2026-12-15

Pendientes del Loop 23 (Comida).

### Agregado

- **Cancelar cuenta:** una mesa abierta por error, sin platos, se cancela y queda libre.

### Cambiado

- **Un plato anulado que ya se cocinó sale del stock como pérdida** y aparece en Pérdidas de Reportes.
- **El costo del menú del día suma el de sus opciones,** así Márgenes muestra cuánto deja de verdad.
- **Un plato con receta no recibe stock:** la compra se registra en sus insumos.

## [0.25.0] - 2026-12-15

Loop 23: Comida (mesas, cocina, menú del día y recetas). Cada pieza se enciende por separado y cada regla es un ajuste del negocio.

### Agregado

- **Rubros nuevos:** Restaurante o menú, Pollería, y Juguería o cafetería. Cada uno trae encendido lo que suele usar.
- **Funciones que se encienden en Ajustes:** Mesas, Para llevar, Cocina en pantalla, Comanda impresa, Menú del día, y Recetas y costo por plato.
- **Mesas** (Operación):
  - Cada sucursal ve sus mesas como libres, ocupadas o por cobrar, con el tiempo que llevan ocupadas y el mozo que las atiende.
  - La cuenta se arma en rondas, cada plato con su nota ("sin ají"), y se puede cambiar de mesa.
  - Los pedidos para llevar tienen número del día (1, 2, 3…) y, si el negocio lo pide, el nombre del cliente.
- **Cocina:** cada ronda aparece al instante, la más antigua primero. Pasados 15 minutos se marca como demorada. "Listo" avisa al mozo. La comanda también se puede imprimir en ticketera.
- **Precuenta y cobro:**
  - Precuenta impresa con el aviso "Precuenta. No es comprobante de pago."
  - Cobro de toda la cuenta o por platos. Cada parte es una venta con su ticket, boleta o factura, y la comisión del mozo.
- **Menú del día:** el cliente elige entrada y segundo, y paga un solo precio. La cocina ve cada opción, y cada una descuenta su propio stock.
- **Recetas:**
  - Al vender un plato se descuentan sus insumos.
  - La ficha muestra el costo por plato y Márgenes muestra su ganancia.
  - La caja muestra cuántos platos alcanzan con los insumos de la sucursal.
- **"Agotado hoy":** el plato sale de la carta de la sucursal hasta el día siguiente.
- **Ventas por mozo** en Reportes.
- **Ajustes de comida:**
  - Cuándo se descuentan los insumos: al cobrar o al mandar a cocina.
  - Si se puede dividir la cuenta.
  - Si se puede cerrar la caja con cuentas abiertas: solo avisar o no dejar cerrar.
  - El nombre en "para llevar".
  - Los nombres de las mesas de cada sucursal.
  - Una explicación del IGV reducido para MYPE de restaurantes.
- **Roles nuevos:** Mozo y Cocina. Permisos nuevos: `TABLES_SERVE` y `KITCHEN_VIEW`.

## [0.24.0] - 2026-11-26

Loop 22: Traspasos entre sucursales.

### Agregado

- **Sucursales** en Ajustes: el dueño las agrega y las renombra. Cada negocio trae una incluida, y la plataforma fija desde `/panel` cuántas tiene contratadas.
- **Traspasos** (Catálogo), para negocios con dos o más sucursales:
  - **Enviar:** la mercadería sale del origen con su costo, sus lotes (primero el que vence antes) y sus series. Queda "en camino" y no se puede vender en ningún local.
  - **Recibir:** se cuenta lo que llegó. Lo que llegó de menos pide un motivo y queda como pérdida en Reportes.
  - **Enviado y recibido** en un paso, para quien lleva la mercadería él mismo.
  - **Cancelar:** mientras está en camino, la mercadería vuelve al origen.
  - **Documento interno de traslado** (T-000001), en ticket o A4, con el aviso "Documento interno de traslado. No reemplaza a la guía de remisión."
- **Ficha del producto:** el stock, la cuadrícula de talla y color, los lotes y las series de cada sucursal, y lo que está en camino, aparte del stock.
- **Permiso nuevo** `STOCK_TRANSFER`: administrador en todas las sucursales y encargado en la suya.

## [0.23.0] - 2026-11-26

Loop 21: Mayoristas de mostrador (extra pagado `WHOLESALE`).

### Agregado

- **Precio por cantidad** en la ficha de cada producto: hasta 3 escalas por presentación (por ejemplo, desde 12 u. a S/ 4.50).
- **Tipos de cliente** en Ajustes, como "Maestro de obra": un porcentaje menos y precios fijos por producto. Cada cliente puede tener su tipo, y la lista de clientes se filtra por tipo.
- **La caja:**
  - Pregunta **"¿Para quién?"** y recalcula toda la venta con el precio de ese cliente.
  - Tacha el precio normal y dice por qué bajó el precio.
  - Avisa cuando faltan 3 unidades o menos para la siguiente escala.
  - Gana siempre el precio más bajo; los descuentos nunca se suman.
- **Sin internet:** la caja guarda los precios por mayor junto al catálogo. Al sincronizar se acepta un precio por mayor que estuvo vigente en la semana anterior.
- **Proformas** (Operación):
  - Numeradas (P-000001), con días de validez (7 por defecto, de 1 a 90, en Ajustes).
  - Se imprimen en ticket o en A4 y se comparten por WhatsApp con el aviso "Proforma. No es comprobante de pago".
  - Se venden en un toque: se respeta el precio de la proforma salvo que hoy sea menor, y una vencida se cobra a precios de hoy.
  - Se duplican a precios de hoy o se anulan. Una proforma se convierte una sola vez y no aparta stock.
- **Reportes:** cuánto se vendió a precio por mayor y cuánto se dejó de cobrar frente al precio normal.
- **Permisos nuevos:** `PRICES_WHOLESALE_MANAGE` y `QUOTES_CREATE`.

## [0.22.0] - 2026-11-22

Loop 20: Citas y agenda.

### Agregado

- **Agenda** (Operación), para barberías, salones y talleres:
  - El día con una columna por profesional; en el celular, una lista por profesional.
  - **Nueva cita:** cliente de la lista o nuevo, uno o varios servicios, con quién y una hora libre.
  - **Sin cruces:** un profesional no puede tener dos citas a la vez.
  - **Recordatorio por WhatsApp** con el mensaje listo.
  - Llegó, no vino o cancelada; se avisa si el cliente faltó antes.
  - **Cobrar la cita** en un toque: la venta lleva los servicios al precio de hoy y al profesional como quién atendió, para sus comisiones.
- **Ajustes de la agenda:** horario, días que no atiende, tamaño del turno y duración de cada servicio.

## [0.21.0] - 2026-11-22

Loop 19: Comparar con SUNAT (SIRE).

### Agregado

- **Comparar con SUNAT** (extra pagado), en Tu mes con SUNAT: se sube la propuesta del registro de compras o de ventas descargada del portal SIRE (TXT o ZIP) y el sistema muestra:
  - facturas a tu RUC que no registraste;
  - compras registradas que SUNAT no tiene, y que por eso no darán crédito del IGV;
  - comprobantes emitidos que SUNAT no tiene;
  - montos distintos.
- El panel interno muestra el nombre de cada extra y permite activar "Comparar con SUNAT".

### Seguridad

- El archivo del SIRE no se guarda y debe ser del RUC del negocio.
- Toda petición de más de 8 MB se rechaza antes de leerla.

## [0.20.0] - 2026-11-22

Loop 18: Panel interno.

### Agregado

- **Panel interno** (`/panel`), solo para operadores de la plataforma con verificación en dos pasos:
  - **Resumen:** negocios, ingreso mensual esperado, cobrado en el mes, por cobrar y quiénes necesitan atención.
  - **Negocios:** buscador por nombre, dueño o celular, con filtro por estado (prueba, al día, por vencer, en gracia, vencido o suspendido).
  - **Detalle de cada negocio:**
    - Registrar pagos (Yape, Plin, transferencia o efectivo), que no se editan ni se borran.
    - Precio acordado y nota interna.
    - Activar o quitar la facturación electrónica.
    - Suspender y reactivar.
  - **Ajustes:** días de prueba, días de gracia, precio general e instrucciones de pago.
- **Aviso de cobro para el dueño** en cada pantalla: cuando termina la prueba, cuando vence, en gracia o vencido, con las instrucciones de pago.
- **Suspensión sin perder nada:** el equipo ve cómo pagar, los datos se conservan y un pago que pone al día reactiva el negocio.

### Seguridad

- Los operadores solo se dan de alta por configuración (`platform.operators`), nunca desde la web. Si no eres operador, el panel responde como si no existiera.
- Cada acción del panel queda auditada.

## [0.19.0] - 2026-11-22

Loop 17: Tu mes con SUNAT.

### Agregado

- **Tu mes con SUNAT** (Análisis), para el dueño o quien configura el negocio:
  - Cuándo vence la declaración según el último dígito del RUC, con el cronograma oficial 2026.
  - Ventas del mes con su valor, IGV, exonerado e inafecto.
  - Compras con el IGV de sus facturas.
  - Lo que tocaría pagar (estimado): IGV y pago a cuenta de renta según el régimen, o la cuota y la categoría del Nuevo RUS.
  - Avisos: compras de S/ 2 000 o más pagadas en efectivo, y Nuevo RUS cerca o pasado de sus topes.
  - Descarga completa para el contador.
- **Recordatorio al celular** tres días antes y el día en que vence la declaración.
- Un negocio sin RUC ve cómo elegir su régimen en Ajustes.

### Cambios internos

- La tasa del IGV quedó en un solo lugar (`IgvRates`), compartida por facturación y por el resumen del mes.
- Índices por día en ventas, devoluciones y compras.

## [0.18.0] - 2026-11-22

Loop 16b: lo que faltaba mejorar en la facturación.

### Agregado

- **Factura a crédito:** una venta fiada con factura lleva "Crédito", el monto pendiente y la cuota con su fecha, como exige SUNAT. El plazo lo elige cada negocio (15 días por defecto). Aceptada por el ambiente de pruebas de SUNAT.
- **Cliente en el comprobante:** en la caja, la boleta o factura se emite a un cliente de la lista, buscado o creado ahí mismo con nombres y apellidos separados. Una venta fiada nombra a quien debe.
- **Datos del cliente según cada negocio** (Ajustes): el celular, el documento y la dirección se piden nunca, al fiar, al facturar o siempre. Lo de SUNAT solo aparece para quien factura. La ficha del cliente guarda su dirección.
- **Descargas:** el XML firmado y la constancia de SUNAT de cada comprobante, desde Ventas.
- **RUC completado solo:** el padrón público de SUNAT se carga cada semana. Al escribir un RUC se completan la razón social y la dirección, o se avisa si no está activo.

### Seguridad

- Las descargas piden permiso en la sucursal del comprobante. Si el comprobante es de otra sucursal, responde como si no existiera.
- La carga del padrón usa una dirección fija y solo reemplaza el padrón vivo cuando la descarga parece completa.

### Cambios internos

- Una responsabilidad por clase en la facturación: configuración, impuestos de producto, consultas, resumen diario y revisión diaria.
- Pruebas separadas por tema, con un SUNAT falso compartido.

## [0.17.0] - 2026-11-22

Loop 16: facturación electrónica propia, directo a SUNAT y sin PSE ni OSE.

### Agregado

- **Régimen tributario** (Ajustes, para todos): Sin RUC, Nuevo RUS, RER, MYPE Tributario o General. El Nuevo RUS nunca emite facturas.
- **Facturación electrónica** (extra pagado, apagado por defecto), con una guía de cinco pasos en Ajustes: datos del negocio, firma digital, usuario SOL secundario, prueba con el ambiente de pruebas de SUNAT y paso a la emisión real.
- **En la caja:** el selector Ticket · Boleta · Factura sobre el botón Cobrar, con el documento del cliente solo cuando hace falta (factura, o boleta de más de S/ 700).
  - El comprobante se firma en la misma operación que la venta, con numeración por serie y sucursal sin huecos.
  - El ticket impreso lleva el emisor, el desglose de impuestos, el QR y la leyenda de SUNAT.
- **Envío a SUNAT** en segundo plano:
  - Las facturas y sus notas salen al momento. Las boletas van en el resumen diario.
  - Se reintenta con esperas crecientes.
  - La lista central de pendientes despierta a los negocios que nadie abrió antes de que venza un plazo.
- **Notas de crédito automáticas** al anular o devolver una venta con comprobante.
- **IGV por plan:** general (18 %) o MYPE restaurante u hotel (10.5 % en 2026 y 15 % en 2027). Productos exonerados e inafectos.
- **Impuesto a las bolsas (ICBPER):** S/ 0.50 por bolsa.
- **Ventas** muestra los comprobantes del día con su estado.
- **Revisión diaria** con avisos de plazos por vencer, certificado por vencer y notas que no pudieron emitirse.

### Seguridad

- El certificado y la clave SOL se guardan cifrados por negocio y nunca vuelven al navegador ni a los registros.
- Cambiarlos pide de nuevo la contraseña (y el código de dos pasos si está activo) y avisa a todos los dueños.
- Los extras pagados solo los enciende la plataforma, nunca el propio negocio.
- Los comprobantes no se pueden reescribir ni borrar en la base de datos.
- El XML se arma con DOM y las respuestas se leen sin DOCTYPE ni entidades externas.

### Pruebas

- Aceptados por el ambiente de pruebas de SUNAT (código 0): una factura con bolsas y su nota de crédito.
- Un resumen diario fue recibido y tiene su ticket. Su resultado final queda pendiente porque la consulta de ese ambiente falla del lado de SUNAT.
- Recorrido en navegador `e2e/invoicing-journey.mjs` (15 de 15).

## [0.16.0] - 2026-11-21

Loop 15, entrega 4b: llaves de la API pública.

### Agregado

- **Llaves de la API** (Ajustes): el dueño crea una llave de solo lectura para otro sistema, como el de su contador, eligiendo qué podrá leer: productos (nombres, precios y stock, nunca costos) o ventas (sucursales y ventas de cada día). La llave se muestra una sola vez y se revoca en un toque.
- **API pública** en `/api/public/v1`: `GET /products`, `GET /branches` y `GET /branches/{id}/sales?day=`, con la cabecera `Authorization: Bearer dk_…`.

### Seguridad

- Las llaves se guardan solo como SHA-256 en la base central y se comparan en tiempo constante. La API pública es una puerta aparte: no lee cookies, solo acepta GET, limita a 120 consultas por minuto por llave y rechaza igual una llave mala, revocada o de un negocio suspendido.
- El contrato de la API declara que esas rutas se abren con llave y no con la sesión.

## [0.15.0] - 2026-11-21

Loop 15: base de plataforma.

### Agregado

- **Eventos del negocio:** venta, anulación, devolución, cierre de caja y stock que baja a su mínimo quedan registrados en la misma transacción del cambio. Cada consumidor lee a su ritmo, reintenta con esperas crecientes y se pausa tras diez fallas seguidas sin frenar a los demás.
- **Reglas automáticas** (Ajustes): cinco plantillas que solo avisan (caja descuadrada, venta grande, venta anulada, devolución en dinero y venta sin internet), leídas como una frase, con interruptor e historial. Lo que avisan queda en Avisos; el celular recibe solo el nombre de la regla. Tope de 50 avisos por día y por regla.
- **Tiempo real:** Inicio, Ventas y Caja se actualizan solas cuando hay una venta, anulación, devolución o cierre en otro equipo. El canal solo dice qué tipo de cosa pasó.
- **Datos propios** (Ajustes y fichas): hasta 20 campos de texto, número, fecha, lista o sí o no para productos y clientes, revisados en el servidor; archivar un campo no borra sus valores.
- **Conexiones** (Ajustes): webhooks firmados con HMAC-SHA256 hacia sistemas externos, con clave mostrada una sola vez y guardada cifrada, envío de prueba, historial y reintentos propios hasta seis veces.

### Seguridad

- Los webhooks solo van a direcciones `https` públicas en el puerto 443, sin redirecciones; cada dirección resuelta se revisa antes de cada envío para no llegar nunca a la red interna.
- Los eventos, el canal en tiempo real y las notificaciones no llevan nombres ni datos personales.

### Pruebas

- Recorrido `e2e/platform-journey.mjs`: regla desde plantilla, dato propio en un producto, conexión con su clave y pantalla de ventas que se actualiza sola.

## [0.14.0] - 2026-11-21

Loop 14: boutiques.

### Agregado

- **Tallas y colores** en el formulario del producto: se escriben una vez como fichas, con tallas listas de un toque (XS a XL, calzado 35 a 42, niños, jean) y colores comunes; el sistema arma cada combinación ("M · Negro") y una cuadrícula permite quitar las que no se venden.
- **Cuadrícula de stock** por talla y color en la ficha, con totales por fila y columna y las combinaciones agotadas en rojo.
- **Mostrador:** se elige la talla y el color de un toque cada uno; lo que no existe con la otra elección no aparece y lo agotado se ve como tal.
- **Etiquetas** con nombre del negocio, producto, talla y color, precio y código de barras, en hoja A4 de 24 o en rollo de 50 × 25 mm. Las variantes sin código reciben uno propio EAN-13 con el prefijo 20 de GS1, que nunca choca con uno de fábrica.
- **Recorrido de boutique** (`e2e/boutique-look.mjs`): ficha con cuadrícula, formulario, mostrador y etiquetas impresas en A4 y en rollo.
- **Reportes comparados:** cada gráfico muestra el período anterior como sombra, una línea de promedio y la diferencia al pasar el cursor; las cifras principales cuentan al cargar y Lo más vendido muestra la parte del total y si subió o bajó.

## [0.13.0] - 2026-11-20

Loop 13: perder menos plata.

### Agregado

- **Lo que se perdió**, en Reportes: la mercadería que salió sin venderse, a lo que costó, por motivo, producto y persona, comparada con el período anterior.
- **Toma de inventario guiada** (Productos › Contar la tienda): el encargado la empieza, cualquiera que venda cuenta desde el celular sin ver cuánto dice el sistema, y el encargado revisa lo que falta y lo que sobra en soles antes de confirmar todo junto. Lo vendido mientras se cuenta no se toma como pérdida.
- **Qué pedir** (Compras): lo que conviene comprar para 7, 14 o 30 días, según lo vendido en cuatro semanas y el mínimo de cada producto, agrupado por proveedor, en cajas enteras y listo para enviar por WhatsApp.
- **Márgenes** (Productos): los precios que dejan poco o pierden plata, con el precio que lo arregla y un botón para aplicarlo.
- **Descargar todos mis datos** (Ajustes, solo el dueño): un archivo con productos, stock, ventas, devoluciones, clientes, proveedores, compras y movimientos, para Excel.

### Cambiado

- Un negocio que lleva 15 minutos sin uso libera sus conexiones, y las actualizaciones de base de datos van de a 4 negocios a la vez.
- Las pruebas comparten sus ayudantes y la búsqueda sin tildes vive en un solo lugar; los recorridos tienen una base común.

### Seguridad

- La cantidad contada tiene un tope, la descarga de datos va de una en una por negocio y con tiempo límite, y los CSV neutralizan más formas de fórmula.

## [0.12.2] - 2026-11-20

Pase de diseño 2027, segunda parte.

### Cambiado

- Mi cuenta usa los mismos bloques que Ajustes; sus formularios ya no se visten de ticket.
- Las cajas de texto toman los colores de donde están: papel dentro del ticket y superficie en el resto, también en tema oscuro.
- En Equipo, el rol es una etiqueta discreta.
- Reportes y Comisiones comparten un solo selector de período.
- Medición de velocidad en un celular modesto: todas las pantallas principales aparecen en menos de 2,5 segundos.

### Corregido

- En tema oscuro ya se ve lo que se escribe al agregar un trabajador.

## [0.12.1] - 2026-11-20

Pase de diseño 2027, primera parte.

### Cambiado

- Todas las pantallas comparten el mismo marco, el mismo borde y las mismas piezas: encabezado, barra de filtros, secciones, lista de avisos, ajustes, aviso flotante y estado vacío.
- Las esperas muestran la forma de lo que viene en vez de un círculo girando.
- "Para dejar listo tu negocio" es una franja compacta con solo el paso siguiente abierto; lo vendido hoy queda a la vista también en el celular.
- Las comparaciones sin datos previos lo dicen en gris, sin celebrar como si fuera una subida.
- El selector de día se lee en palabras (Hoy, Ayer, vie 14 nov) y abre el calendario con un clic.
- Productos oculta la columna de presentación cuando todo se vende por unidad.

## [0.12.0] - 2026-11-20

Loop 12: arranque rápido.

### Agregado

- Importar productos desde Excel: plantilla para descargar, vista previa que marca cada fila como nueva, repetida o con error, e importación de todo o nada con su stock inicial.
- La lista "Para empezar" en el inicio del dueño: productos, primera venta, cómo maneja el dinero, su equipo y avisos en el celular, cada paso marcado por lo que el negocio hace de verdad.
- Un negocio recién registrado entra a su inicio, con los pasos para empezar.

### Seguridad

- La importación exige administrar productos, y el stock inicial exige además permiso de stock; un nombre importado nunca se ejecuta como fórmula al exportarlo.

## [0.11.0] - 2026-11-20

Loop 11: venta sin internet.

### Agregado

- El mostrador sigue vendiendo si se va el internet o se cae el servidor: guarda el catálogo en el equipo, busca en él y cobra con un ticket provisional que se imprime y comparte.
- Las ventas guardadas suben solas al volver la conexión, con su hora real, una sola vez y a nombre de quien las hizo.
- Una franja en el mostrador dice si no hay internet, cuántas ventas esperan y cuáles no se pudieron subir.
- Ajuste en Caja: "Seguir vendiendo si se va el internet" (activado por defecto).
- Ventas marca las que llegaron sin internet y las cobradas a un precio anterior.
- El sistema abre sin conexión: guarda sus pantallas en el equipo, nunca las respuestas del servidor.

### Seguridad

- Una venta sin internet solo conserva un precio que el producto tuvo de verdad en los días previos; no se aceptan fechas futuras ni ventas con más de 7 días.
- Sin internet no se fía y Yape o Plin quedan por confirmar.

## [0.10.0] - 2026-11-20

Loop 10 (reportes y avisos) y el rediseño completo de la interfaz.

### Agregado

- Reportes: ventas, ganancia, ticket promedio y devoluciones por día, semana, quincena o mes, comparados con el período anterior; ventas por día y por hora, lo más vendido, quién vendió y lo que no se mueve; descarga en Excel.
- Avisos: poco stock, por vencer, fiado atrasado, pagos por confirmar, deudas con proveedores, separados vencidos, órdenes atrasadas y límite del Nuevo RUS, cada uno con su enlace para resolverlo.
- Notificaciones en el celular sin costo y resumen del día a la hora que elija el negocio.
- Pantalla Avisos: lo que pide atención, activar avisos en este celular, silenciar avisos por persona y reglas del negocio.
- Inicio por rol: quien ve los números entra a un resumen del día; quien solo vende entra al mostrador.
- Color del negocio, elegido en Ajustes entre colores probados para leerse bien de día y de noche.
- Buscador de pantallas y acciones con Ctrl + K y una campana con los avisos.

### Cambiado

- Nueva interfaz en todas las pantallas: menú lateral agrupado con el ticket del día, barra inferior en el celular, tema claro, oscuro y alto contraste, y letra IBM Plex.
- Gráficos propios e interactivos, que se recorren con el teclado y muestran sus datos en una tabla.
- Tablas ordenables; el orden y el filtro de Productos y Clientes se hacen en el servidor, sin esconder a nadie detrás de la primera página.
- Ingreso y registro con la marca de la plataforma, que sale de la configuración, y la barra de pasos del registro.

### Corregido

- Al cambiar de negocio, el menú ya no muestra datos del negocio anterior.
- En "Lo que se acaba primero" los servicios ya no aparecen antes que los productos.
- El cierre de caja muestra siempre lo contado y la hora real del cierre.
- El menú ya no falla para quien no puede ver dinero.

### Seguridad

- La búsqueda de clientes vuelve a exigir permiso para vender, fiar o ver reportes, con una prueba que lo vigila.
- Al salir, la pantalla de ingreso vuelve al color de la plataforma.

## [0.9.0] - 2026-11-19

Loop 9: servicios, comisiones y órdenes de trabajo.

### Agregado

- Comisiones por servicio o producto, como porcentaje o monto fijo por unidad, con una comisión distinta por persona si se quiere.
- Cada negocio elige si la comisión sale de lo cobrado o del precio normal, a quién va la de un producto, cada cuánto se revisa y si se registran los pagos.
- La comisión se calcula al vender y queda guardada; una devolución la descuenta.
- Pantalla Comisiones: cada persona ve lo suyo; quien administra ve al equipo, lo que se debe y paga, en efectivo desde la caja o por otro medio.
- Órdenes de trabajo para talleres y servicio técnico: recepción con estado y accesorios, presupuesto sin tocar stock, respuesta del cliente por trabajo con su medio, firma exigible, avance y cobro solo de lo aprobado.
- Pantalla Órdenes con un paso principal a la vez, presupuesto y aviso por WhatsApp e impresión de la orden para firmar.
- Nuevas funciones del negocio: Comisiones y Órdenes de trabajo; nuevos permisos para ver y pagar comisiones.

### Cambiado

- Equipo, Mi cuenta, Comisiones, Órdenes y Salir viven en el menú "Más", para que la barra quepa en cualquier pantalla.
- Una venta puede registrarse al precio acordado antes, en separados y órdenes.

### Seguridad

- Una prueba impide que dos tipos de la API compartan nombre.
- Un encargado de sucursal solo ve las comisiones de sus sucursales.
- No se cobra un medicamento controlado al entregar un separado o una orden.

## [0.8.0] - 2026-11-19

Loop 8: devoluciones, cambios, anulaciones y separados.

### Agregado

- Anular una venta el mismo día: todo vuelve al estante y el dinero se devuelve como se pagó.
- Devolver productos de una venta después, con motivo, eligiendo si cada uno vuelve al estante o está dañado. Nunca se devuelve más de lo vendido.
- Lo devuelto vuelve a los mismos lotes y números de serie, con el costo que tenía en la venta.
- Si la venta fue fiada, lo devuelto baja primero la deuda del cliente y solo el resto se devuelve como dinero.
- El efectivo devuelto sale de la caja y nunca más de lo que hay.
- Cambios: después de una devolución, "Vender el cambio" lleva al mostrador.
- Separados: reservar productos con un adelanto y una fecha límite, registrar abonos, entregar cuando está pagado y cancelar devolviendo lo pagado por defecto. Lo separado no se vende a otro.
- Pantalla Separados con los abiertos, lo que falta cobrar, los vencidos y los cerrados.

### Cambiado

- La lista de ventas marca las anuladas y las que tienen devoluciones, y el resumen del día muestra lo devuelto.
- La caja muestra en su desglose las devoluciones, los pagos a proveedores y los cobros de fiado y separados.

### Corregido

- En celular, el sello del ticket ya no ensancha la hoja mientras se anima.

### Seguridad

- Anular, devolver y cancelar un separado piden el permiso de anular y respetan el monto del rol.
- No se devuelve dinero de un pago por Yape o Plin que no está confirmado o que no llegó.

## [0.7.0] - 2026-11-19

Loop 7: compras y proveedores.

### Agregado

- Proveedores con nombres y apellidos por separado, o razón social y nombre comercial, con RUC o DNI, celular, días de crédito y nota opcionales.
- Compras con comprobante opcional (factura, boleta, guía o nota de venta, con serie y número por separado), productos por la presentación en que llegaron, lotes, vencimientos y series.
- Cada compra suma stock y costo en un solo paso. El costo deja fuera el IGV solo si el negocio usa crédito fiscal y el comprobante es factura.
- Pago al contado o deuda con el proveedor con fecha de vencimiento, pagos posteriores que nunca superan la deuda y lista de lo que vence pronto.
- El efectivo pagado del cajón sale de la caja.
- Precio sugerido que mantiene el margen, que solo cambia si alguien con permiso lo acepta.
- Pantalla Compras con compras, deudas por pagar y proveedores.

### Cambiado

- Clientes y proveedores revisan nombres, celulares y documentos con las mismas reglas.
- En celular, Compras está en el menú "Más".

### Seguridad

- Un rol limitado a su sucursal solo ve y paga las compras de esa sucursal.

## [0.6.0] - 2026-11-19

Loop 6: fiado y clientes.

### Agregado

- Clientes con nombres, apellido paterno y apellido materno por separado, o razón social y nombre comercial para empresas. Solo los nombres son obligatorios; celular, DNI, RUC o carné de extranjería y nota son opcionales.
- Fiado como función propia (`CUSTOMER_CREDIT`), activa por defecto en bodega, minimarket, ferretería, distribuidora, repuestos y taller.
- Una venta puede pagarse en parte y fiar el resto, o fiarse completa. Solo lo pagado entra a la caja.
- Límite de fiado opcional por cliente: lo que lo pasa debe caber en el monto del rol de quien fía.
- Cuenta del cliente que no se edita ni se borra, con el saldo después de cada movimiento y desde cuándo debe.
- Abonos por cualquier medio de pago, nunca mayores que la deuda, que entran a la caja como cobros de fiado.
- Los abonos por Yape o Plin que nadie vio llegar pasan por "Pagos por confirmar". Si no llegaron, la deuda vuelve a subir con un movimiento nuevo y una explicación.
- Pantalla Clientes con saldos, filtro de los que deben, ficha con movimientos, registro de abonos y recordatorio por WhatsApp con el saldo.
- Fiar desde el mostrador: elegir o anotar al cliente, pagar una parte y ticket con lo pagado, lo fiado y el saldo.
- El resumen del día muestra lo fiado y lo cobrado.

### Cambiado

- Equipo, Mi cuenta y Salir pasan al menú "Más" en pantallas angostas, para que la barra muestre el nombre del negocio.
- El desglose de la caja muestra las ventas en efectivo y los cobros de fiado.

### Corregido

- Un abono con una sucursal inexistente responde "no encontrado" en vez de un error interno.

## [0.5.0] - 2026-11-19

Loop 5: venta, cobro y caja.

### Agregado

- Venta en el servidor para productos simples, presentaciones, peso, variantes, lotes, series y servicios.
- El stock baja con cada venta y nunca se venden lotes vencidos.
- Venta sin stock con lista por regularizar, y opción para que el dueño la bloquee.
- Descuentos según el límite de cada rol y código de control interno por venta.
- Caja en el servidor con cuatro modos: solo ingresos, compartida, por trabajador y varias cajas.
- Apertura, ingresos, retiros, cierre con conteo a ciegas y diferencias explicadas.
- Efectivo del día sin abrir caja: sencillo inicial, gastos y conteo opcional.
- Confirmación posterior de pagos con Yape y Plin, y registro de quién atendió cada línea.
- Catálogo de venta que busca por nombre, marca, código o moto compatible y filtra por línea.
- Productos alternativos cuando uno no se puede vender, y lo más vendido antes de buscar.
- Pantalla de venta real en celular y computadora, conectada a productos, stock, cobro y caja.
- Cobro con vuelto, Yape, Plin, transferencia y tarjeta, con atajos de teclado y venta recuperable al recargar.
- Ticket de control interno para imprimir o compartir.
- Producto varios: vender algo aún no registrado con nombre, precio y cantidad, sin tocar el stock. Queda en la lista "Por registrar" de Productos, y el dueño decide qué roles pueden usarlo.
- Medicamentos controlados: se marcan en la ficha, siempre exigen receta y su venta queda bloqueada hasta definir su control con un químico farmacéutico. El mostrador ofrece sus alternativos y nunca los sugiere en lugar de otro producto.
- La ficha del producto permite elegir hasta 5 alternativos, que el mostrador ofrece cuando el producto se agota, vence o está bloqueado.
- Pantalla de caja: modo de caja por sucursal, efectivo del día con sencillo, gastos y conteo, abrir y cerrar caja con conteo a ciegas, ingresos, retiros, ventas por medio de pago y pagos de Yape o Plin por confirmar.
- Pantalla Ventas: ventas de cualquier día con total, cantidad, medios de pago, ventas de hasta S/ 5 para la boleta diaria del Nuevo RUS y ganancia estimada sin productos varios. Cada ticket se puede imprimir o compartir otra vez, y lo vendido sin stock queda por regularizar hasta que alguien lo revisa.
- Ajustes de venta en Caja: el dueño decide si se vende sin stock y qué medio de pago viene marcado.

### Cambiado

- En celular, "Salir" está en Mi cuenta para que la barra muestre el nombre del negocio.

### Seguridad

- El resumen de ventas con montos solo llega a quien ve la caja o los reportes de toda la sucursal, para que el conteo a ciegas siga siendo honesto.
- Un producto varios no puede llevar el nombre de un producto que se vende con receta.

### Eliminado

- Prototipo de venta con negocios de ejemplo.

## [0.4.1] - 2026-11-18

### Corregido

- Se guardan en git 12 archivos del servidor que la regla `out/` de `.gitignore` dejaba fuera. Desde esta versión, el proyecto compila desde una copia limpia.

### Agregado

- Historial de versiones, etiquetas en git y reglas de versionado.

## [0.4.0] - 2026-11-18

Loop 4: productos e inventario.

### Agregado

- Productos y servicios con presentaciones, variantes, lotes, series e IMEI.
- Historial de stock que no se puede editar ni borrar.
- Entradas, salidas, conteo físico y avisos de vencimiento y stock bajo.
- Pantalla de productos.

### Problema conocido

- Esta versión no compila desde una copia limpia. Usar 0.4.1 o una posterior.

## [0.3.0] - 2026-11-18

Loop 3: acceso, negocios y permisos, con el ciclo de calidad.

### Agregado

- Registro, inicio de sesión, recuperación de acceso y verificación en dos pasos.
- Una base de datos por negocio, selector de negocios, equipo, roles y permisos.
- Rubros de negocio como archivos de datos.
- Contrato de la API, código de rastreo, límite de peticiones y protección contra operaciones repetidas.
- Revisión automática de calidad con `quality.cmd`.

### Cambiado

- El repositorio se separó en los proyectos `frontend` y `backend`.
- Los módulos de identidad y equipo pasaron a arquitectura hexagonal.

### Problema conocido

- Esta versión no compila desde una copia limpia. Usar 0.4.1 o una posterior.

## [0.2.0] - 2026-11-18

Loop 2: base del proyecto.

### Agregado

- Servidor seguro con acceso negado por defecto y registro de auditoría.
- Base de datos local para desarrollo.

## [0.1.0] - 2026-11-18

Loop 1: prototipo de venta.

### Agregado

- Pantalla de venta con datos de ejemplo.
- Sistema visual compartido.
