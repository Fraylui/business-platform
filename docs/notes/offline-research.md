# Investigación: venta sin internet

Fecha: 2026-11-20.

## Qué hacen otros sistemas

| Sistema | Qué funciona sin internet | Límites | Fuente |
|---|---|---|---|
| **Xelera POS** (Perú, competidor directo) | Vender: la venta se guarda en el equipo y se sube sola al volver la conexión | Sin detalles públicos; casi todo viene de la propia empresa | [Revista Economía](https://www.revistaeconomia.com/?p=143398), [GetApp](https://www.getapp.co.uk/software/2388961/xelera-pos) |
| **Shopify POS** | Efectivo y medios propios; productos ya cargados en el equipo; descuentos preconfigurados | No crea productos nuevos ni pedidos con envío; recibos por correo y stock se sincronizan al volver | [Shopify: vender sin conexión](https://help.shopify.com/en/manual/sell-in-person/shopify-pos/selling-offline), [modo de conexión débil](https://changelog.shopify.com/posts/poor-connection-mode-for-pos-checkout) |
| **Square** | Pagos guardados en el equipo que se procesan al reconectar; se ven como pendientes | Hay que reconectar dentro de 24 o 72 horas según el equipo; tope por pago y total; el vendedor asume el riesgo | [Square: pagos sin conexión](https://squareup.com/help/us/en/article/7777-process-card-payments-with-offline-mode), [límites de tiempo](https://squareup.com/help/us/en/article/8106) |

## Lo que permite el navegador (2026)

- **Sincronizar en segundo plano no funciona en iPhone:** Safari no soporta Background Sync hasta iOS 26.5. Hay que enviar las ventas al abrir el sistema o al volver la conexión mientras está abierto. Fuentes: [caniuse](https://caniuse.com/wf-background-sync), [firt.dev](https://firt.dev/notes/pwa-ios/).
- **El almacenamiento puede borrarse:** en iPhone un sitio puede perder sus datos si no se usa por días. Hay que pedir almacenamiento persistente, subir pronto y avisar cuánto queda sin subir. Fuente: [MagicBell, límites de PWA en iOS](https://www.magicbell.com/blog/pwa-ios-limitations-safari-support-complete-guide).
- **Chrome en Android**, el celular más común en nuestros clientes, sí guarda la aplicación y los datos de forma confiable.

## Qué tomamos

1. Solo se vende sin internet. Lo demás (productos, compras, caja, reportes) espera la conexión, como en Shopify.
2. La venta se guarda en el equipo con su hora real y una clave única. Al volver, se sube sola y el servidor la registra con esa hora, una sola vez.
3. Se cobra en efectivo, Yape o Plin (quedan por confirmar) o tarjeta en el POS del banco. El fiado no, porque el límite de crédito necesita el saldo actual.
4. Hay un tope de tiempo como Square: lo que no se sube en 72 horas se avisa en rojo, y nunca se borra solo.
5. El ticket sin internet lleva un número provisional y el definitivo se asigna al subir.
