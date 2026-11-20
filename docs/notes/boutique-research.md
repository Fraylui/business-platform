# Investigación: boutiques (ropa, zapatillas, lencería)

Fecha: 2026-11-20. Pedido del dueño del proyecto: cubrir a quienes venden ropa, zapatillas, pantalones, polos, lencería y similares.

## Cómo trabajan

- **Venden por redes además del local:** una boutique que vendía solo por Instagram y WhatsApp gastaba de 15 a 20 minutos de conversación por cada venta: mostrar fotos, confirmar la talla, pasar el número de Yape y revisar el depósito. Sus ventas iban de S/ 2 500 a S/ 8 000 al mes según el algoritmo ([KOM](https://kom.pe/casos-exito-tienda-woocommerce-lima-peru/)).
- **La moda online crece:** creció 28 % en el primer semestre de 2025. Las plataformas extranjeras (Shein, Temu) pasaron del 25 % al 40 % de las ventas en línea ([KOM](https://kom.pe/tienda-online-ropa-peru-devoluciones/)).
- **WhatsApp:** lo usa más del 90 % de los usuarios digitales del Perú ([ComputerWeekly](https://www.computerweekly.com/es/cronica/Los-multiagentes-cobran-presencia-entre-las-mypes-peruanas)).
- **Compran por mayor:** en Gamarra se compra por docena o por serie (un surtido de tallas por modelo), con precio por cantidad ([América TV](https://www.americatv.com.pe/noticias/util-e-interesante/galerias-gamarra-ropa-bonita-y-barata-precios-mayor-n459072)). La proporción de tallas de esa compra ("curva") viene de la práctica del rubro y está por confirmar con proveedores.
- **Cambios por talla:** cada marca talla distinto, y el calzado o los vestidos de fiesta tienen más de 30 % de devoluciones en línea ([KOM](https://kom.pe/tienda-online-ropa-peru-devoluciones/)).
- **Cambios y la ley:** Indecopi considera abusivo prohibir todo cambio o exigir empaques sellados, incluso en outlets. Revisó cláusulas que excluían ropa interior y trajes de baño, sin un criterio claro sobre higiene ([El Peruano](https://elperuano.pe/noticia/285672-te-negaron-un-cambio-por-el-empaque-indecopi-declara-abusiva-esa-condicion-informate), [LP Derecho](https://lpderecho.pe/indecopi-no-aceptar-cambios-ni-devoluciones-constituye-clausula-abusiva/)). El sistema no debe imprimir "no hay cambios" por defecto.
- **Tienda en línea:** desde la Ley 32495 (noviembre de 2025), toda tienda en línea debe tener un Libro de Reclamaciones virtual visible ([KOM](https://kom.pe/tienda-online-ropa-peru-devoluciones/)).

## Lo que ofrecen los sistemas de referencia

- **Cuadrícula de variantes:** muestra cada combinación de talla y color, con precio y stock cargados en bloque ([Odoo, tiendas de ropa](https://www.odoo.com/es/industries/clothing-store), [Ecosire](https://ecosire.com/es/industries/clothing-store)).
- **Etiquetas con código de barras** impresas desde el sistema ([Square](https://squareup.com/us/es/pos/retail)).
- **Stock de todas las tiendas** y paso de prendas entre locales ([Shopify POS](https://www.shopify.com/es/blog/punto-de-venta-para-minoristas-de-ropa)).
- **Cambios** indicados en el ticket, **fidelización**, y **tienda física y en línea con el mismo stock**.

## Qué ya tenemos y qué falta

| Necesidad de la boutique | Hoy | Falta |
|---|---|---|
| Talla y color por prenda | Variantes con un solo nombre ("M Negro") | **Cuadrícula talla × color**: se definen las tallas y los colores y el sistema crea cada combinación; stock y código por casilla |
| Cargar una compra por serie o docena | Compras por producto | **Compra por curva**: "3 series de S-M-L-XL" llena la cuadrícula de una vez |
| Etiquetas con precio y código | Códigos de barras por variante | **Imprimir etiquetas** (generar el código si no tiene) |
| Fotos | No hay | **Fotos por producto y por color** |
| Vender por WhatsApp e Instagram sin perder 20 minutos | Ticket por WhatsApp | **Catálogo para compartir**: un enlace con fotos, precios y solo las tallas que hay, desde el que el cliente pide por WhatsApp con el mensaje ya armado |
| Pedidos por redes: separar, cobrar por Yape y enviar | Separados con abonos | Pedido desde el catálogo que entra como separado, con dirección de envío |
| Cambio de talla | Devoluciones y cambios | Cambio en un solo paso desde la cuadrícula (talla por talla) |
| Saber qué tallas se venden y reponer bien | Lo más vendido por producto | **Ventas y stock por talla**; reposición sugerida por talla |
| Temporadas y liquidación | Descuento por línea de venta | **Descuento por colección o temporada** con fechas |
| Clientas frecuentes | Clientes | **Fidelización**: descuento o puntos por cliente frecuente |
| Política de cambios en el ticket | Ticket de control interno | Texto configurable, sin prohibiciones que Indecopi considere abusivas |
| Libro de reclamaciones (si vende en línea) | No hay | Con el catálogo en línea |

## Orden propuesto para boutiques

1. **Cuadrícula talla × color**, con stock y código por casilla, venta rápida eligiendo talla y color, y ventas y stock por talla.
2. **Etiquetas** con precio y código de barras.
3. **Fotos y catálogo para compartir** por WhatsApp e Instagram, con pedido que entra como separado.
4. **Compra por curva**, temporadas y fidelización.

Las piezas 1 y 2 también sirven a calzado, deportes y joyería. La 3 sirve a cualquier negocio que venda por redes.
