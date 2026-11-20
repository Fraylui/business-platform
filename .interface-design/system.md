# Design system: Precisión

The rules every screen follows. The tokens live in `frontend/src/styles/tokens.css`, the frame in `frontend/src/components/shell/`, and the research in `docs/notes/design-research.md`.

## Who and what

- **Who uses it:** the owner of a small shop in Peru (bodega, pharmacy, hardware, clothing, workshop) and their counter staff. They use it on a phone behind the counter, often with a queue waiting, and on a laptop at night to check the numbers.
- **What they do most:** charge a sale in seconds, know how much money is in the drawer, and see what is running out.
- **How it should feel:** like a precise instrument on a working counter. It is calm and exact, with numbers that can be trusted at a glance. It is never playful and never decorated.

## Domain

- **Places and objects:** the counter, the receipt tape, the drawer, the shelf, the notebook of debts (the "cuaderno" for "fiado"), the price tag and the scanner beep.
- **Colors of that world:** white thermal paper, near-black ink, the bank green of a paid stamp, the ballpoint blue of the notebook, the amber of a warning sticker and the red of an urgent sign.
- **Signature:** **the receipt tape.**
  - The sale in progress is a strip of thermal paper with a torn edge and amounts in mono type, and it keeps its paper colors in every theme.
  - It appears in the counter tape, the finished sale, the printable ticket, the paid stamp, the cash count, the day's ticket in the menu, and the ticket that holds the sign-in and sign-up forms.
  - Nothing else in the app uses paper.

## Rejected defaults

| Default | What we do instead |
|---|---|
| Colored sidebar | Same family as the canvas (`--shelf`), separated by a soft rule |
| Metric cards with an icon on the left and a big number | Figures set in type: large tabular numbers with a plain label, and a comparison sentence ("50 % más que ayer") |
| Several bright accents | One accent, the brand color, used only for the single main action and the current selection |

## Tokens (names come from the shop)

- **Surfaces, from low to high:**
  - `--well`: inputs, which sit inset and slightly darker
  - `--counter`: the canvas
  - `--shelf`: the sidebar and quiet panels
  - `--shelf-raised`: cards, menus and dialogs
  - Each step changes only 2 to 4 % of lightness.
- **Ink, four levels:**
  - `--ink`: primary text
  - `--ink-mid`: secondary text
  - `--ink-soft`: metadata
  - `--ink-faint`: placeholders and disabled text
- **Rules:**
  - `--rule-soft` for separators inside a card
  - `--rule` as the standard
  - `--rule-strong` for emphasis and for high contrast
  - All rules are translucent, never solid hex.
- **Meaning:**
  - `--sign`: the brand accent and the one main action. It is built from `--accent-h` and `--accent-c`, and each business picks it in Ajustes from a fixed set that is safe for contrast.
  - `--stamp`: paid and success.
  - `--notebook`: credit, debts and information.
  - `--warn`: running out and attention.
  - `--danger`: destructive actions and errors.
  - Each has a `-wash` tint for backgrounds.
- **Themes:**
  - Light, dark, and the device default, chosen per person with `data-theme`.
  - High contrast through `data-contrast="high"`.
  - The business accent is painted before the first render from storage, so it never flashes.

## Type

- **IBM Plex Sans** for everything (Geist was dropped because it read as generic). Headings are semibold with tight tracking (`-0.022em`); they never use forced uppercase.
- **IBM Plex Mono** only on the receipt tape, figures in tables and codes.
- Figures are always tabular. Money is the largest thing on the screen where money is the point.
- **Scale:**
  - Page title: 28 to 32 px
  - Section title: 16 px semibold
  - Body: 15 to 16 px
  - Metadata: 13 to 14 px
  - Hero figure: 36 to 60 px

## Space, shape and depth

- **Space:** a 4 px base. Controls are 36 to 48 px tall, and 44 px or more on touch screens. Pages have 16 px gutters on phones and 32 px on computers.
- **Radius:**
  - 8 px for controls and menu items
  - 12 px for buttons and choices
  - 16 px for cards and dialogs
  - Pills only for counts
- **Depth:** a soft rule plus a 1 to 2 px shadow (`--lift`) on raised surfaces. Floating layers such as menus, the palette and sheets use `--float`. In dark mode, depth comes from rules, not shadows.

## Frame

- **Computer:**
  - A 240 px side menu grouped by work: Operación, Catálogo, Personas, Análisis and Negocio.
  - Above the menu sit the business mark, the alerts bell and the search box (Ctrl + K). Below it sit the theme switch, the account and the exit.
- **Phone:**
  - A top bar with the business, search and the bell.
  - A bottom bar with Vender, Ventas, Caja, Productos and Más; Más opens a sheet with everything.
  - On the counter, the bottom bar gives way to the payment dock, and Más moves to the top bar.
- **Command palette:**
  - Matching ignores accents and word order.
  - Screens whose name matches come first, then the rest of the results.

## Motion

- 120 to 200 ms, decelerating (`cubic-bezier(0.2, 0.9, 0.3, 1)`), with no bounce.
- Only for things that appear or move in place: the palette, sheets and the paid stamp.
- Motion is turned off under `prefers-reduced-motion`.

## States

- Every control has hover, focus-visible, active and disabled states.
- Every list has loading, empty and error states. Empty states tell people what to do next, in plain Spanish.

## Shared pieces (use them; never copy their markup)

Pass of 2026-11-20: every screen is built from these, in `components/ui/page.tsx` and `components/ui/settings.tsx`.

| Piece | Use |
|---|---|
| `Page` | The frame of every screen: one width (max 72rem) and one left edge everywhere. `measure="reading"` keeps forms and settings to a shorter measure on that same edge |
| `PageHeader` | The area in mono capitals, the title, one line of lead, and the screen's actions on the right |
| `Toolbar` | Filters and period controls that stay in view while scrolling, inside the page edges; never stretched with negative margins |
| `Section` | A titled part of a screen: title, one line of why, an optional action |
| `Empty` | A list with nothing yet: a dashed shelf label aligned with the list, with the next action. Never a giant centered title |
| `Unavailable` | A screen this role cannot use, or a function that is off: why, and where it is turned on |
| `Loading` | Waiting drawn as the shape of what comes (screen, list or block). Never a lone spinner |
| `Notice` | The short confirmation that floats above the bottom for a moment |
| `AlertList` | What needs attention, each row leading to where it is solved; "Todo en orden" in the paid green when empty |
| `SettingsBlock`, `SaveStatus`, `Switch` | A setting (why on the left, controls on the right), the saving line, and the on/off control in ink |

**Rules learned in the pass:**
- Comparisons never celebrate missing data: with nothing before, they say "Sin ventas … para comparar" in neutral.
- A column where every row says the same thing is hidden.
- A start list shows what is done in one line and only the next step open.
- Code is never copied between screens: if a second screen needs it, it becomes a shared piece first.

## Patterns already built

- **Choice grid** (Ajustes > color and theme): buttons with `role="radio"`, a 48 px height and a 12 px radius. The selected one gets `border-ink` and `bg-shelf`; the others `border-rule`.
- **Settings card:** `rounded-2xl border border-rule bg-shelf-raised p-5 sm:p-6 shadow-lift`. It has a 16 px semibold title, one line of help in `--ink-soft`, and saves itself, with "Guardado" as feedback.

- **Start by role** (`/inicio`): whoever reads the numbers (owner or `REPORT_VIEW`) lands here after signing in; whoever only sells is sent to the counter. It has a greeting by the hour, a "Ir a vender" main action, and the day as one raised card: the hero figure, the change against yesterday and a strip of three figures. "Pide tu atención" lists the alerts as rows with their count, linking to the fix, or says "Todo en orden" in the paid green. "En la caja" shows what should be in the drawer and today's payment mix, and "Lo que más sale hoy" shows the top five. On a phone, attention comes right after the day.
- **Access frame:** the platform mark (and the name from `NEXT_PUBLIC_PLATFORM_NAME`, never from the code) at the top, the sign and the lead, and the form on a paper ticket. Multi-step forms show a row of segments above the ticket. On a phone the content starts at the top; on a computer it is centered.
- **Submit button on forms:** 52 px tall, 18 px semibold, in the business accent. The 28 px label is kept for "Cobrar" only.
- **Switch:** 40 × 24 px, `role="switch"`. When on it is ink, never the business accent, so a screen full of settings stays calm and the accent is left for the one main action.
- **Alerts screen** (`/avisos`): sections in the settings layout (title and help on the left). "Ahora" lists the current alerts. "En este celular" turns notifications on for this device. "Lo que tú recibes" mutes alerts for this person only. "Reglas del negocio" (`BUSINESS_CONFIGURE`) saves each change by itself.
