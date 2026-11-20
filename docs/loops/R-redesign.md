# Rediseño: identidad y experiencia de primer nivel

## Objetivo

Que la plataforma se vea y se sienta como un SaaS de primer nivel, al nivel de Linear, Stripe, Vercel, Shopify o Notion, con identidad propia, y que cada pantalla resuelva su trabajo con la menor cantidad de pasos, en celular y computadora.

La investigación está en `docs/notes/design-research.md`.

## Decisiones del usuario (2026-11-19)

1. **El diseño va primero.** Se pausa el Loop 10 (avisos y reportes quedan guardados en su rama) y se rediseña antes de sumar módulos.
2. **Claro y oscuro a elección**, o siguiendo al dispositivo.
3. **La marca es configurable.** Nombre, logo y colores los pone el dueño de la plataforma cuando quiera; el código nunca los fija.
4. **No copiar a nadie.** Se toma qué problema resuelve cada referencia y se crea una identidad propia.

## Cómo se debe sentir

| Rasgo | Qué significa |
|---|---|
| **Elegancia profesional** | Jerarquía clara, tipografía cuidada, color con intención, espacio que respira |
| **Potencia empresarial** | Datos, tablas, reportes, controles y aprobaciones bien resueltos |
| **Personalización** | Cada negocio elige su acento, su inicio y cómo ve sus datos |
| **Intuitivo** | El trabajador aprende solo; el dueño encuentra todo en segundos |

## Entregas

| # | Entrega | Resultado |
|---|---|---|
| 1 | Direcciones visuales | Una página con tres propuestas en claro y oscuro (inicio y mostrador), para que el usuario elija |
| 2 | Sistema de diseño | Temas generados desde base, acento y contraste; tipografía; materiales; componentes (botones, campos, tablas, tarjetas, gráficos, paneles, avisos, carga); movimiento |
| 3 | Nuevo armazón | Barra lateral en computadora, navegación inferior en celular, buscador y paleta de comandos (Ctrl + K), selector de negocio y sucursal, campana de avisos, cambio de tema |
| 4 | Inicio por rol | Un panel de inicio armado con bloques que cada negocio ordena |
| 5 | Pantallas, por grupos | Vender y caja; productos e inventario; ventas, devoluciones y separados; clientes y fiado; compras; comisiones y órdenes; reportes; equipo y cuenta; registro e ingreso |
| 6 | Cierre | Recorridos en navegador en claro y oscuro, accesibilidad, rendimiento en celular sencillo y versión |

## Reglas

- Cada pantalla se revisa con capturas en celular y computadora, en claro y oscuro, antes de darla por terminada.
- Nada de librerías pesadas: el diseño premium debe cargar rápido en un Android sencillo.
- Contraste accesible (WCAG AA) en ambos temas.
- Lo que ya funciona no se rompe: los recorridos actuales deben seguir pasando.

## Después del rediseño

- Terminar el Loop 10 con la campana y los avisos ya en el armazón nuevo.
- Mapa de necesidades de MYPES, negocios de servicios y emprendimientos, con investigación, para planear los módulos que faltan.
- Panel interno del dueño de la plataforma (Loop 13), con el diseño nuevo.

## Avance (2026-11-19)

Dirección elegida por el equipo (el dueño delegó: "tú elígelo"): **Precisión**. Refero y Mobbin se descartaron por ser de pago; la investigación de `docs/notes/design-research.md` basta.

Hecho en la rama `redesign`:

- **Sistema de diseño (entrega 2, base):** colores en OKLCH generados desde `--accent-h`, `--accent-c` y `--neutral-h` (`frontend/src/styles/tokens.css`); temas claro, oscuro (`data-theme` o el del dispositivo) y alto contraste (`data-contrast="high"`); tipografía Geist y Geist Mono; títulos sin mayúsculas forzadas y con cifras tabulares.
- **Armazón (entrega 3):** `frontend/src/components/shell/` con menú lateral agrupado (Operación, Catálogo, Personas, Análisis), barra inferior en celular con "Más", paleta Ctrl + K que busca sin tildes, campana de avisos conectada al módulo de alertas, selector de negocio y selector de tema que se recuerda sin parpadeo.
- Capturas de revisión con `node frontend/e2e/look.mjs <prefijo> <rutas…>` (en Git Bash, con `MSYS_NO_PATHCONV=1`).

Pendiente: el acento por negocio desde la configuración, el inicio por rol (entrega 4) y rehacer cada grupo de pantallas (entrega 5): mostrador, ventas, productos, caja, clientes, compras, reportes, equipo y acceso.
