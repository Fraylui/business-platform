# Investigación: diseño de un SaaS de primer nivel

Hecha el 2026-11-19 para el rediseño. No se copia ninguna interfaz: se toma qué problema resuelve cada decisión y se adapta a dueños y trabajadores de MYPES en Perú.

## Qué hace cada referencia y por qué

| Referencia | Decisión | Problema que resuelve | Fuente |
|---|---|---|---|
| **Linear** | Genera cada tema desde tres valores (color base, acento y contraste) en un espacio de color perceptual (LCH), en vez de definir 98 variables | Temas claros, oscuros y de alto contraste coherentes y accesibles sin trabajo manual; personalización sin romper el diseño | [Linear: cómo rediseñamos la interfaz](https://linear.app/blog/how-we-redesigned-the-linear-ui) |
| **Linear** | Barra lateral más tenue que el contenido; encabezados y filtros simplificados; títulos en Inter Display; menos ruido visual y más densidad | El contenido manda; se encuentra todo rápido | [Linear: renovación de marzo 2026](https://linear.app/changelog/2026-03-12-ui-refresh), [Linear: nueva interfaz](https://linear.app/changelog/2024-03-20-new-linear-ui) |
| **Linear** | Todo se hace con teclado y una paleta de comandos | Velocidad para quien usa el sistema todo el día | [Análisis del estilo Linear](https://www.buildmvpfast.com/blog/linear-aesthetic-tokens-density-keyboard-first-ux-2026) |
| **Vercel (Geist)** | Un sistema propio: colores de alto contraste y accesibles, tipografía sans y mono, "materiales" (radios, rellenos, bordes y sombras) y componentes reutilizables | Coherencia total entre productos y rapidez para construir | [Geist](https://vercel.com/geist) |
| **Stripe** | La tabla es la interfaz principal; los gráficos solo cuando una tendencia necesita forma; cálculos transparentes y valores por defecto inteligentes | Mucha información sin caos; confianza por claridad | [Análisis del panel de Stripe](https://www.925studios.co/blog/stripe-dashboard-design-breakdown), [Stripe según Blake Crosley](https://blakecrosley.com/guides/design/stripe) |
| **Shopify (Polaris)** | Lenguaje "Pro": eficiencia para las tareas diarias del comerciante; lo grande y contrastado atrae, lo pequeño y suave es para trabajar; líneas solo en tablas; íconos reconocibles | El comerciante trabaja rápido y sin pensar | [Polaris: lenguaje Pro](https://polaris.shopify.com/design/pro-design-language), [Polaris: espacio](https://polaris.shopify.com/design/space) |
| **Ramp** | Automatiza lo normal y pide revisión humana solo en lo que sale de la regla; aprobaciones en el flujo | Control sin burocracia | [Ramp: aprobaciones](https://ramp.com/streamlined-approvals), [Ramp: diseño para finanzas](https://ramp.com/blog/designing-for-better-finance-partnerships) |
| **Airtable** | Los mismos datos en lista, galería, kanban, calendario y línea de tiempo, a elección | Cada negocio ve su información como trabaja | [Airtable: vistas](https://airtable.com/product/views), [Interface Designer](https://support.airtable.com/docs/interface-designer-overview) |
| **Notion** | Todo es un bloque que se arrastra; "/" abre el menú; bases de datos dentro de páginas | Cada equipo arma su propio espacio | [Notion: bloques](https://www.notion.com/help/guides/block-basics-build-the-foundation-for-your-teams-pages) |
| **Figma** | Panel de propiedades contextual: muestra solo lo que aplica a lo seleccionado | Mucha configuración sin abrumar | Conocimiento del producto |
| **Apple y Framer** | Tipografía cuidada, composición con aire, movimiento con propósito y transiciones suaves | Sensación premium y de calidad | Conocimiento del producto |

## Qué tomamos para nuestra plataforma

| Principio | Cómo se aplica aquí |
|---|---|
| **Tema generado, no pintado** | Cada tema sale de color base, acento y contraste en OKLCH. El dueño de la plataforma pone la marca; cada negocio puede elegir su acento. Claro, oscuro y alto contraste salen solos |
| **Marca configurable** | Nombre, logo, colores y textos comerciales salen de configuración, nunca del código |
| **El contenido manda** | Navegación tenue y lateral en computadora; barra inferior y botón principal grande en celular |
| **Rápido para el que trabaja todo el día** | Paleta de comandos y buscador global (Ctrl + K), atajos de teclado, acciones en un toque |
| **Tablas de verdad** | Tablas densas, ordenables, con filtros y columnas a elección; gráficos solo para tendencias |
| **Vistas a elección** | Lista, tarjetas, kanban o calendario según el módulo (órdenes, separados, compras) |
| **Inicio personalizable** | Un panel de inicio por rol armado con bloques que cada negocio ordena |
| **Ajustes contextuales** | La configuración aparece donde se usa, en paneles laterales, no en menús escondidos |
| **Confianza por claridad** | Montos grandes y legibles, cálculos que se explican, historial y "quién hizo qué" visibles |
| **Movimiento con propósito** | Transiciones cortas que orientan; nada que haga lenta la pantalla en un celular sencillo |

## Lo que cambia por nuestro contexto

- Muchos usuarios trabajan con celulares Android de gama baja y conexión inestable: el diseño premium debe ser liviano, sin librerías pesadas ni animaciones costosas.
- Las tiendas tienen mucha luz y poco tiempo: alto contraste, botones grandes donde se cobra y letra legible.
- El dueño y el trabajador no son la misma persona: el inicio cambia según el rol.

## Investigación de gráficos y tablas (2026-11-19)

Qué hacen hoy los referentes y qué adoptamos:

- **Cloudflare (2026):**
  - Las vistas de análisis de un dominio comparten un solo rango de tiempo y un solo conjunto de filtros.
  - En febrero de 2026 restilizó sus gráficos de monitoreo, con mejor contraste y barras apiladas.
  - Sus gráficos y tablas se exportan como imagen.
  - Fuentes: [paneles personalizados](https://developers.cloudflare.com/changelog/post/2026-04-22-custom-dashboards-ga/), [mejoras de análisis](https://developers.cloudflare.com/changelog/post/2026-02-09-analytics-enhancements), [observabilidad](https://developers.cloudflare.com/changelog/2026-02-06-observability-ui-refresh).
- **Stripe:**
  - Sus gráficos permiten elegir el rango y compararlo con otro período.
  - Sus tablas son compactas, con filtros por las preguntas reales del negocio (fecha, estado, monto) y búsqueda en todas partes.
  - Fuentes: [gráficos del inicio](https://support.stripe.com/questions/dashboard-home-page-charts-for-business-insights), [patrones de gráficos](https://docs.stripe.com/stripe-apps/patterns/chart-layout).
- **Tendencia 2026:** más densidad y menos decoración, gráficos interactivos, tablas accesibles y vistas según el rol. Fuente: [anatomía de paneles SaaS 2026](https://www.saasframe.io/blog/the-anatomy-of-high-performance-saas-dashboard-design-2026-trends-patterns).

Aplicado en Reportes:

- **Filtros:** una barra fija con el período y el rango que gobierna toda la pantalla.
- **Cifras principales:** comparación con el período anterior y una minilínea de tendencia.
- **Por día:**
  - Columnas para una semana.
  - Curva suave (monótona, sin inventar picos) para quincena y mes, con guía vertical al pasar el cursor y recorrido con flechas del teclado.
- **Por hora:** columnas, con las horas fuertes en el color del negocio.
- **Medios de pago:** barra segmentada con colores validados para daltonismo (`dataviz/validate_palette.js`, en claro y oscuro).
- **Rankings:** barras finas con el monto al final.
- **"Ver los datos":** cada gráfico también puede verse como tabla.

Siguiente: tablas de módulos ordenables y filtrables (Productos, Clientes, Compras), con filas compactas y escaneables.
