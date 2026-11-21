# Loop 14: boutiques

## Objetivo

Que una tienda de ropa, zapatillas o lencería maneje cada prenda por talla y color sin escribir cada combinación a mano, venda eligiendo talla y color de un toque, sepa qué tallas tiene y cuáles se venden, e imprima sus etiquetas con precio y código de barras.

Versión al cerrar este loop: `v0.14.0`. La base de plataforma pasa a ser el Loop 15.

Lo investigado está en `docs/notes/boutique-research.md`. Sirve también a calzado, deportes y joyería.

## Lo que se construye, en este orden

| # | Pieza | Qué resuelve |
|---|---|---|
| 1 | **Ejes de variante** (Talla, Color u otros, hasta dos por producto) | Se escriben las tallas y los colores una vez y el sistema crea cada combinación con su nombre ("M · Negro") |
| 2 | **Cuadrícula** de stock por talla y color en la ficha del producto | Ver de un vistazo qué combinaciones hay y cuáles faltan |
| 3 | **Vender eligiendo talla y color** en el mostrador | Un toque por eje, en vez de buscar en una lista larga |
| 4 | **Etiquetas** con nombre, talla, color, precio y código de barras, para imprimir en hoja o en impresora de etiquetas; el código se genera si la prenda no tiene | Etiquetar la mercadería nueva en minutos |

Después, en otros loops: fotos y catálogo para compartir, compra por curva, ventas y reposición por talla, temporadas y fidelización.

## Reglas

- Cada producto tiene cero, uno o dos ejes; cada variante tiene un valor por eje y no se repiten combinaciones.
- El nombre de la variante se arma solo con sus valores, para que la venta, el ticket y los reportes digan lo mismo.
- Los productos de antes, con variantes de nombre libre, siguen funcionando igual.
- Los códigos generados por el sistema usan el prefijo interno 20–29 de GS1, que nunca choca con un código de fábrica.
