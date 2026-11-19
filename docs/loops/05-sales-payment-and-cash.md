# Loop 5: venta, cobro y caja

## Objetivo

Que cualquier negocio venda en segundos todo lo que ofrece, en una sola venta y con un trabajo ordenado: medicinas por pastilla, ropa por talla, arroz por kilo, un celular con su IMEI y un corte de cabello. Cada venta descuenta el stock, registra el dinero y deja rastro.

Versión al cerrar este loop: `v0.5.0`.

## Lo que se toma del sistema de la botica

Ese sistema ya se probó simulando días de trabajo. Estas prácticas pasan a ser la base, sin copiar su código ni su diseño.

| Práctica | Por qué se mantiene |
|---|---|
| Buscar a la izquierda y la venta a la derecha | Se ve todo sin cambiar de pantalla |
| Vender en 2 clics: producto y Cobrar, con Efectivo ya elegido | Es la venta más común |
| Buscar por nombre o escanear, sin obligar a escanear | El sistema antiguo fracasó por exigir el escáner |
| `Enter` agrega el primer resultado | Atiende rápido con el teclado |
| "Lo que más sale" a un toque | Evita buscar lo de siempre |
| Elegir la presentación dentro de la línea de venta | Pastilla, blíster o caja se cambian sin volver a buscar |
| Precio guardado por presentación, nunca multiplicado | Un blíster puede costar menos que 10 pastillas |
| Atajos `F2` buscar, `F4` cómo paga, `F8` cobrar | Permite trabajar sin mouse |
| La venta abierta se recupera al recargar | Un corte no hace perder lo ya marcado |
| El servidor recalcula los precios | Nadie puede cobrar otro precio desde el navegador |
| Si un precio cambió, se avisa antes de cobrar | Se cobra lo que se le dijo al cliente |
| Todo o nada: si un producto falla, no se vende ninguno | No quedan ventas a medias |
| Ticket con "CONTROL INTERNO" y código `CI-00000001` | Nunca se confunde con una boleta o factura |
| Descuento visible, con tope y registrado | El dueño sabe quién rebajó qué |
| Si un producto no se puede vender, sugiere alternativos elegidos por el dueño | No se pierde la venta cuando falta una marca |
| Cada presentación aparece con su precio en el resultado | Pastilla, blíster o caja se agregan con un solo toque |
| La búsqueda acepta partes de palabras, como "amox 500" | Nadie tiene que escribir el nombre completo |
| El lector USB y la cámara agregan el producto exacto | Un escaneo rápido nunca agrega el producto anterior |
| La venta abierta se actualiza si otra caja vendió o cambió un precio | Se evita cobrar con datos viejos |
| Quien vende ve sus ventas del día y el dueño ve todas | Cada persona ve lo que le corresponde |
| El ticket impreso mide solo lo que ocupa | No se desperdicia papel |

## Cómo vende cada tipo de producto

| Lo que se vende | Qué pide la pantalla | Qué hace el stock |
|---|---|---|
| **Producto simple** | Nada: entra con un toque | Descuenta la cantidad |
| **Presentaciones** | Pastilla, blíster, caja o pack | Descuenta según el factor |
| **Peso o medida** | Cantidad o monto, como un cuarto de kilo | Descuenta en milésimas |
| **Tallas y colores** | La variante | Descuenta esa variante |
| **Lote y vencimiento** | Nada: sale primero lo que vence antes | Nunca toma lotes vencidos |
| **Serie o IMEI** | La unidad exacta | Marca esa unidad como vendida |
| **Con receta** | Confirmar que se revisó la receta | Queda registrado quién confirmó |
| **Servicio** | Quién lo atendió, si hay varios | No toca el stock |
| **Misma clase de producto, varias marcas** | Elegir la marca en los resultados, cada una con su precio | Cada marca lleva su propio stock |
| **Repuesto o accesorio para moto** | Buscar por el modelo de la moto, como "Pulsar 180" | Descuenta el producto elegido |

Los filtros por línea de producto ordenan la búsqueda, y el resumen del día muestra cuánto vendió cada línea.

## Cada negocio trabaja distinto

Dos negocios del mismo rubro pueden necesitar cosas diferentes. Por eso la venta se adapta a lo que cada negocio activa, nunca a su rubro.

**Reglas:**

1. **Un solo sistema para todos.** El código pregunta por una capacidad o un ajuste, nunca por el rubro.
2. **Solo se ve lo que se usa.** Quien no vende por talla nunca ve tallas.
3. **El rubro solo propone el punto de partida.** El dueño puede cambiar cada ajuste después.
4. **Mezclar está permitido.** Una botica puede vender juguetes y una barbería, productos.
5. **Las reglas de integridad no se configuran:** dinero, stock, historial y vencidos funcionan igual para todos.

| Lo que el dueño decide | Opciones | Empieza en | Alcance |
|---|---|---|---|
| **Vender sin stock** | Avisar y permitir, o bloquear | Avisar y permitir | Negocio |
| **Medios de pago** | Efectivo, Yape, Plin, transferencia y tarjeta | Efectivo, Yape y Plin | Negocio |
| **Modo de caja** | Los cuatro modos | Solo ingresos | Sucursal |
| **Impresión** | Al tocar Imprimir o automática en cada venta | Al tocar Imprimir | Sucursal |
| **Tamaño de papel** | 58 mm, 80 mm o A4 | 58 mm | Sucursal |
| **Pantalla inicial** | Lo que más sale, o solo el buscador | Lo que más sale | Negocio |
| **Quién atendió** | Pedirlo o no | Pedirlo si hay servicios | Negocio |
| **Descuentos** | Límite por rol | Límites del rol | Rol |

| Negocio | Cómo se ve su venta |
|---|---|
| **Bodega con una persona** | Toques rápidos, sin caja formal y ticket solo cuando el cliente lo pide |
| **Botica con turnos** | Presentaciones, vencimientos, receta y caja por turno |
| **Tienda de celulares** | Elegir IMEI, garantía en el ticket y bloqueo sin stock |
| **Ropa y calzado** | Talla y color al agregar, con varias cajas si crece |
| **Barbería que vende productos** | Servicio con quien atendió y productos en la misma venta |
| **Ferretería** | Venta por metro, kilo o caja, con buscador directo |

## Intuitivo para quien atiende

El sistema se adapta a la persona que vende, aunque nunca haya usado uno.

| Regla | Cómo se comprueba |
|---|---|
| Hace su primera venta sin que nadie le explique | 5 personas reales lo intentan sin ayuda |
| Aprende lo básico en 5 minutos | Se mide con esas 5 personas |
| Una venta común toma 2 toques | Recorrido en navegador |
| Una sola acción principal por pantalla | Revisión de pantallas |
| Palabras del negocio, sin términos técnicos | Revisión de textos |
| Cada error dice qué pasó y qué hacer | Revisión de mensajes |
| Las pantallas vacías enseñan el siguiente paso | Revisión de pantallas |
| Solo aparece lo que ese negocio usa | Recorrido con negocios distintos |
| Botones grandes y letra ajustable | Revisión en celular y computadora |
| Nada se pierde si se equivoca o se corta la conexión | Recorrido en navegador |

## Decisiones

1. **Vender sin stock:** se permite con una advertencia y cada dueño puede bloquearlo. El stock nunca baja de 0: lo vendido de más va a una lista "por regularizar".
2. **Siempre se bloquea** lo vencido, lo archivado y lo que lleva lote o serie sin existencias, porque hay que saber qué unidad salió.
3. **"Sin stock" no es "Agotado".** Sin stock significa que nunca se registró; agotado significa que se acabó.
4. **Cuatro modos de caja por sucursal:** solo ingresos, caja compartida, caja por turno o usuario, y varias cajas. Empieza en solo ingresos, y cambiar de modo no borra el historial.
5. **El dinero son movimientos** que no se editan ni se borran, igual que el stock.
6. **Medios de pago:** efectivo, Yape, Plin, transferencia y tarjeta. Yape y Plin se marcan con un toque, sin mostrar QR.
7. **Una venta cerrada no se edita.** La corrección llega con las devoluciones del Loop 8.
8. **El ticket guarda los datos de su fecha,** aunque después cambien el precio o el nombre.
9. **Toda venta tiene su ticket disponible, se entregue o no.** Al cobrar siempre aparecen Imprimir y Compartir, sin detener el trabajo: si el cliente no lo pide, la siguiente venta empieza al agregar otro producto. Si lo pide después, se entrega desde las ventas del día.
10. **Cada negocio decide en el momento.** Imprimir usa la impresora que tenga el equipo, y ningún negocio está obligado a tener ticketera.
11. **Compartir abre las opciones del equipo,** como WhatsApp, sin costo. La persona elige el contacto, así que el sistema no pide ni guarda el celular del cliente.
12. **Efectivo, Yape y Plin están siempre a un toque, y cada negocio elige cuál viene marcado.** Empieza en Efectivo. El efectivo ofrece Exacto, S/ 10, S/ 20, S/ 50 y S/ 100 según el total, con el vuelto en grande. Escribir el monto recibido es opcional.
13. **El modo solo ingresos también cuida el efectivo.** Muestra cuánto debe haber: sencillo inicial opcional, más ventas en efectivo, menos gastos en efectivo.
14. **Anotar gasto y Contar efectivo son opcionales.** Nunca bloquean la venta y guardan quién lo hizo y a qué hora. Si el conteo no coincide, se muestra cuánto falta o sobra.
15. **Un Yape o Plin se confirma en el celular que recibe el dinero,** nunca mirando la pantalla del cliente. Si quien atiende no puede verlo, el pago queda por confirmar para el dueño.
16. **Cada línea guarda quién atendió,** para calcular comisiones en el Loop 9 sin tener que editar ventas cerradas.
17. **El resumen del día muestra el total de ventas de hasta S/ 5,** para ayudar con la boleta diaria del Nuevo RUS. El sistema no emite esa boleta.
18. **Los medicamentos controlados no se venden con una simple marca de receta.** Quedan bloqueados hasta definir su control con un químico farmacéutico. Construido el 2026-11-19: la ficha los marca, siempre exigen receta, el servidor rechaza su venta y nunca se sugieren como alternativos.
19. **Antes de vender un celular se recuerda revisar la lista blanca.** El IMEI queda guardado en la venta.
20. **La búsqueda de venta encuentra por nombre, marca, código y compatibilidad,** y permite filtrar por marca y línea.
21. **Cualquier negocio puede indicar productos alternativos.** Si uno está agotado, vencido o bloqueado, la venta muestra "En su lugar" solo con alternativos que sí se pueden vender: Panadol por paracetamol genérico, Gloria por Laive o Motul por Castrol.
22. **Un bazar puede vender algo que aún no registró.** La opción "Producto varios" pide nombre y precio, no toca el stock y queda en una lista para registrarlo después. El dueño decide quién puede usarla.

La evidencia está en `docs/notes/sales-and-cash-research.md`.

## Producto varios

Diseño de la regla 22, construido el 2026-11-19.

| Tema | Cómo funciona |
|---|---|
| **Función** | Código `MISC_ITEMS`. Viene activa en bazar y ferretería, y cualquier negocio puede activarla. El servidor rechaza la venta si el negocio no la tiene |
| **Permiso** | `SALES_MISC_ITEM`. Lo tienen el dueño, el administrador y el encargado. El dueño puede dárselo al cajero |
| **Qué se pide** | Nombre, precio y cantidad en unidades enteras. Si la búsqueda no encuentra nada, se ofrece vender lo escrito como producto varios |
| **Stock** | No se toca, porque el producto aún no existe |
| **Costo** | Desconocido. Se guarda como cero y la línea queda marcada, para que la ganancia no se calcule con un costo inventado |
| **Descuento** | No aplica: el precio lo escribe quien vende |
| **Lista por registrar** | Quien gestiona productos ve cada producto varios con nombre, precio, fecha y quién lo vendió. Puede registrarlo como producto o marcar que no se registrará |
| **Historial** | La venta nunca cambia. Registrar el producto después no modifica la venta ni descuenta stock |

## Entregas

| # | Entrega | Resultado |
|---|---|---|
| 1 | Venta en el servidor | Registra la venta, descuenta el stock y aplica las reglas |
| 2 | Cobro y caja en el servidor | Pagos, vuelto, turnos, arqueo y modos de caja |
| 3 | Pantalla de venta real | Reemplaza los datos de ejemplo |
| 4 | Pantalla de caja y ajustes | Abrir, cerrar, ingresos, retiros y modo de caja |
| 5 | Ticket e historial | Imprimir, reimprimir, ventas del día y por regularizar |
| 6 | Cierre | Recorrido completo, revisión de seguridad y versión `v0.5.0` |

## Criterios para cerrar este loop

| Criterio | Cómo se comprueba |
|---|---|
| Una venta mezcla todos los tipos de producto | Pruebas del servidor y recorrido en navegador |
| Un taller vende mano de obra, aceite y casco en una sola venta | Pruebas del servidor y recorrido en navegador |
| Productos iguales de marcas distintas conservan su precio y stock | Prueba automática |
| Buscar el modelo de una moto encuentra lo compatible | Prueba automática y recorrido en navegador |
| Un producto sin stock sugiere solo alternativos disponibles | Prueba automática y recorrido en navegador |
| Un escaneo rápido agrega exactamente el producto escaneado | Recorrido en navegador |
| Cada ajuste cambia la venta solo en ese negocio | Pruebas del servidor y recorrido con negocios distintos |
| La pantalla oculta lo que el negocio no usa | Recorrido en navegador |
| El código de venta nunca decide según el rubro | Prueba de arquitectura |
| El total lo calcula el servidor | Prueba que envía un precio alterado |
| Un precio cambiado se avisa antes de cobrar | Prueba automática |
| Un reintento o doble clic no duplica la venta | Prueba automática |
| Ventas simultáneas nunca dejan stock negativo | Prueba de concurrencia |
| Si una línea falla, no se guarda nada | Prueba automática |
| Nunca se vende un lote vencido | Prueba automática |
| Venta sin stock con aviso, bloqueo y lista por regularizar | Pruebas del servidor y recorrido en navegador |
| Descuentos dentro del límite de cada rol | Pruebas por rol |
| Los cuatro modos de caja funcionan | Pruebas del servidor y recorrido en navegador |
| El arqueo muestra esperado, contado y diferencia | Prueba automática |
| Cobrar en efectivo exacto toma 2 clics y el vuelto se calcula solo | Prueba automática y recorrido en navegador |
| Solo ingresos muestra cuánto efectivo debe haber, sin abrir caja | Pruebas del servidor y recorrido en navegador |
| Gastos y conteos de efectivo quedan registrados y no bloquean la venta | Pruebas del servidor y recorrido en navegador |
| Ventas y movimientos de dinero no se pueden alterar | La base de datos rechaza editar o borrar |
| Un negocio no ve las ventas de otro | Prueba de aislamiento |
| Vender en 2 clics, también en celular y en tema oscuro | Recorrido y revisión de pantallas |
| El ticket nunca dice boleta ni factura | Prueba automática |
| Dar ticket es opcional en cada venta y no frena la siguiente | Recorrido en navegador |
| Una venta anterior se puede imprimir o compartir otra vez | Pruebas del servidor y recorrido en navegador |
| Un negocio sin impresora entrega el ticket con Compartir | Recorrido en celular y computadora |

## Fuera de este loop

- Fiado y clientes: Loop 6.
- Devoluciones, cambios, anulaciones y separados: Loop 8.
- Comisiones de servicios y órdenes de trabajo para talleres: Loop 9.
- Características por producto, como certificación, talla o viscosidad: se define antes del piloto de motos.
- Venta sin internet: Loop 11.
- Facturación electrónica: según lo que pida el piloto.

## Revisión de seguridad del cierre

Hecha el 2026-11-19 sobre todas las rutas nuevas del loop. Cada ruta revisa el negocio, la sucursal y el permiso en el servidor.

| Hallazgo | Corrección |
|---|---|
| El cajero veía el efectivo vendido del día en Ventas y podía calcular lo que el conteo a ciegas debía encontrar | El resumen con montos solo llega a quien ve la caja o los reportes de toda la sucursal. El cajero sigue viendo la lista para reimprimir |
| Producto varios permitía vender un medicamento con receta o controlado escribiendo su nombre | El servidor rechaza un producto varios cuyo nombre coincide con un producto registrado que pide receta |

## Riesgos abiertos

- El ticket de control interno no reemplaza la boleta y debe validarse con un contador antes del piloto.
- El producto es para todo el Perú, y los medios de pago cambian por región. Hay que validar con negocios reales, empezando por Huamanga.
- El cobro por función se aplica en el Loop 13. Mientras tanto, las funciones de este loop quedan disponibles para probar (`docs/decisions/0009-paid-functions.md`).
- El control de Producto varios compara con la primera palabra del nombre de los productos con receta. Un nombre mal escrito a propósito no se detecta; queda en la lista "Por registrar" con quién lo vendió, y se revisará con el químico farmacéutico.
- Ferreterías y mayoristas necesitan proformas y listas de precios, que aún no tienen loop asignado.
