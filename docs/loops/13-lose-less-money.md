# Loop 13: perder menos plata

## Objetivo

Que el dueño sepa cuánta plata pierde, dónde y por qué, y que el sistema le ayude a no perderla: mercadería que desaparece, productos que se vencen, márgenes que se comen las subidas de costo y ventas que se pierden por quedarse sin lo que más sale.

Versión al cerrar este loop: `v0.13.0`. **Cerrado el 2026-11-20**, con las cinco piezas, `quality.cmd` en verde, 21 recorridos y revisiones de código y de seguridad. La base de plataforma pasó a ser el Loop 15.

Lo investigado está en `docs/notes/mype-needs-research.md` (problemas 1 a 5) y `docs/notes/needs-map.md`.

## Lo que ya existe y se aprovecha

- Cada salida de mercadería ya queda registrada con su motivo (pérdida, vencido, uso interno, ajuste, conteo), su valor a costo y quién la hizo.
- El conteo de un producto ya convierte la diferencia en ganancia o pérdida.

## Lo que se construye, en este orden

| # | Pieza | Qué resuelve |
|---|---|---|
| 1 | **Pérdidas del período**, en Reportes | Cuánto se perdió en soles, por motivo, por producto y por persona, comparado con el período anterior |
| 2 | **Toma de inventario guiada** | Contar toda la tienda, o un estante, desde el celular; ver las diferencias en soles antes de confirmar; confirmar todo de una vez |
| 3 | **Reposición sugerida** | Qué pedir y cuánto, según lo que se vende y el mínimo de cada producto, agrupado por proveedor y listo para enviar por WhatsApp |
| 4 | **Margen y precio sugerido** | Cuando una compra sube el costo, avisa que el margen bajó y propone el precio que lo mantiene |
| 5 | **Exportar todos sus datos** | Un archivo con todo lo del negocio: sus datos son suyos |

La cuadrícula de talla por color y las etiquetas para boutiques van en un loop propio, inmediatamente después.

## Reglas

- Las pérdidas se valoran a costo, nunca a precio de venta, y así se dice en pantalla.
- Una toma de inventario no frena la venta: lo vendido mientras se cuenta se descuenta de la diferencia.
- Nada se confirma a medias: la toma entera entra en una sola operación.
- Quien no tiene permiso de ajustar stock puede contar, pero no confirmar.

## Lo que quedó para después

- Contar por lote o por serie dentro de la toma guiada (hoy se cuentan desde la ficha del producto).
- Leer códigos de barras con la cámara al contar.
- El margen objetivo como ajuste del negocio, y un aviso cuando una compra deja un precio por debajo del costo.
- Agregar la caja y el fiado a la descarga de datos.

