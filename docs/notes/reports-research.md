# Investigación: reportes y avisos

Hecha el 2026-11-19 para el Loop 10.

## Qué necesita ver el dueño

| Tema | Lo encontrado | Fuente |
|---|---|---|
| **Lo más vendido** | Lo que más resultado da en una bodega es ordenar la información que ya existe: los 20 productos más vendidos, sus ventas por día de la semana y cuáles se agotan antes del fin de semana | [Kom.pe](https://kom.pe/ia-para-bodegas-minimarkets/) |
| **Lo que no se mueve** | Conviene listar los productos sin movimiento para dejar de comprarlos o ponerlos en promoción | [Kom.pe](https://kom.pe/ia-para-bodegas-minimarkets/) |
| **Margen** | Un punto de venta puede calcular el margen de cada venta y el cierre de caja | [Perú Retail](https://www.peru-retail.com/tienes-una-bodega-te-damos-3-consejos-utiles-para-potenciarla/) |
| **Inventario** | Un mal control de inventario es una causa importante de fracaso de las pequeñas empresas; el inventario inmovilizado y los productos vencidos cuestan | [Repositorio USAT](https://repositorio.usat.edu.pe/bitstreams/b94d5ac0-9fa7-48dc-afce-de44fbc643b5/download) |
| **Competencia** | Los sistemas comerciales ofrecen reportes de ventas e inventario, stock mínimo y reposición | [Bsale](https://apps.apple.com/ph/app/bsale-app/id6498314695), [Perú Retail](https://www.peru-retail.com/retail-custom-solutions-sistema-de-venta-e-inventarios-para-el-sector-retail/) |

## Límites del Nuevo RUS

| Categoría | Ingresos o compras del mes | Cuota | Fuente |
|---|---|---|---|
| **1** | Hasta S/ 5,000 | S/ 20 | [SUNAT orientación](https://orientacion.sunat.gob.pe/3100-04-determinacion-y-pago-categorias-del-nrus), [Trámites Perú](https://tramitesperu.com/sunat/nuevo-rus/) |
| **2** | Más de S/ 5,000 hasta S/ 8,000 | S/ 50 | Las mismas |
| **Fuera del régimen** | Más de S/ 8,000 al mes o S/ 96,000 al año, en ingresos o en compras | Cambia de régimen desde el mes siguiente | Las mismas |

La categoría se define por el mayor entre ingresos y compras del mes. Los montos se guardan como datos que se pueden actualizar, no en el código, y el aviso dice "según lo registrado en el sistema", porque el contador tiene la última palabra.

## Cómo llegar al dueño

| Canal | Lo encontrado | Fuente |
|---|---|---|
| **Notificación en el celular (web push)** | En Android funciona desde el navegador. En iPhone, desde iOS 16.4, solo si la aplicación se agregó a la pantalla de inicio. Sin imágenes ni botones en iPhone | [Apple Developer](https://developer.apple.com/documentation/usernotifications/sending-web-push-notifications-in-web-apps-and-browsers), [MagicBell](https://www.magicbell.com/blog/pwa-ios-limitations-safari-support-complete-guide) |
| **Correo** | El plan gratuito de Resend alcanza para unos 100 correos al día | `docs/notes/project-summary.md` |
| **WhatsApp automático** | Cuesta cerca de S/ 0.10 por aviso | `docs/notes/pricing-strategy.md` |

## Lo que no se encontró

- Una lista oficial de reportes que use una bodega peruana. Se confirmará en el piloto.
- Un anuncio de SUNAT que cambie los montos del Nuevo RUS para 2026.
