# Loop 23: Comida (mesas, cocina, menú y recetas)

Diseño del 2026-12-01. Estudio con fuentes en `docs/notes/food-research.md`.

## Para qué

- **Para quién:** pollerías, menús, juguerías, cafeterías y restaurantes chicos de Huamanga. Hoy no tienen rubro en DARREV (`docs/notes/needs-map.md`).
- **Qué ganan:**
  - Atender rápido y sin errores: el mozo toma el pedido y la cocina lo ve al instante.
  - Saber cuánto ganan por plato y dónde se les va el insumo.
- **Por qué ahora:** es el siguiente punto de la lista (punto 6 de `docs/notes/next-session.md`). El dueño dijo "continua" y dejó la elección del alcance en nuestras manos. Por eso el orden es primero mesas y cocina, y luego recetas.

## Objetivos

1. **Rubros nuevos:**
   - "Restaurante o menú".
   - "Pollería".
   - "Juguería o cafetería".
2. **Mesas:**
   - Plano simple de mesas por sucursal, con su estado: libre, ocupada o por cobrar.
   - Tiempo que lleva ocupada cada mesa, y el mozo que la atiende.
3. **Pedido abierto (la "cuenta"):**
   - Se abre en una mesa o "para llevar".
   - Se le suman platos en varias rondas, cada plato con una nota ("sin cebolla", "bien cocido").
4. **Comanda a cocina:**
   - Cada ronda enviada aparece en la pantalla `/cocina` en tiempo real y se puede imprimir en ticketera de 80 mm.
   - La cocina marca "Listo" y el mozo lo ve.
5. **Precuenta y cobro:**
   - Precuenta impresa.
   - Cobro con la caja de siempre, que puede ser de toda la cuenta o dividida por platos.
   - Cada parte cobrada es una venta normal, con su ticket, boleta o factura.
6. **Menú del día:** un plato con grupos para elegir, por ejemplo "Entrada: sopa o papa a la huancaína" y "Segundo: ...", a un solo precio. Esto es la capacidad `COMBOS`, que ya existe en las categorías pero no tiene código.
7. **"Agotado hoy":** se marca un plato o una opción del menú, y desaparece de la toma de pedidos de esa sucursal hasta el día siguiente.
8. **Recetas:**
   - Un plato descuenta sus insumos del stock al venderse, por ejemplo "1/4 de pollo = 0,25 pollo + 0,15 kg de papa + 1 porción de ensalada".
   - Su costo es la suma de los insumos al costo promedio. Aparece en la ficha y en Márgenes.
9. **Ventas por mozo** en Reportes.
10. **IGV de restaurantes:**
    - Al elegir un rubro de comida, la guía de Ajustes sugiere la tasa reducida para MYPE (8 % + IPM en 2026 y 12 % en 2027). La tasa ya existe como `IgvPlan.MYPE_REDUCED`.
    - Se avisa que lo confirme su contador.

## Fuera de esta parte (segunda parte de comida)

- Delivery con dirección, costo de envío y repartidor.
- Pedidos por WhatsApp o carta digital con QR.
- Propinas.
- Dividir la cuenta en partes iguales.
- Contador de porciones preparadas.
- Factor de merma por insumo.
- Reservas de mesa.

## Lo que haría fallar el loop aunque funcione

- **Que el mozo tarde más que con su libreta.** Tomar un pedido de 4 platos debe tomar menos de 20 segundos en un celular modesto.
- **Que una venta de comida rompa la caja, el stock o los comprobantes que ya funcionan.**
- **Que un negocio que no es de comida vea mesas o cocina.** Todo va detrás de sus capacidades.

## Cómo se construye: opciones

| Opción | Qué es | Ventaja | Costo |
|---|---|---|---|
| **A. Pedido abierto aparte que se convierte en venta (elegida)** | Una entidad nueva, `table_order` con sus líneas, en el módulo `sales`. Al cobrar, cada parte pasa por el mismo camino de venta que la caja. Es el patrón de las proformas (Loop 21) y de las órdenes de trabajo (Loop 9). | La venta, la caja, los comprobantes y la venta sin internet no cambian. | Una tabla y una pantalla más. |
| B. Venta con estado "abierta" | Se agrega un estado a la venta. | Menos tablas. | La venta es un registro fiscal ya cerrado: abrirla toca la numeración, los comprobantes y la caja. Es demasiado riesgo. |
| C. App aparte para restaurantes | Un sistema separado. | Libertad total. | Duplica la caja, el stock y los reportes. Va contra la visión de una sola plataforma. |

## Cada negocio lo arma según lo que necesita

El dueño lo pidió el 2026-12-01: "tiene que ser según las necesidades del usuario". Por eso, cada parte es una función que el negocio enciende y cada regla que cambia de un negocio a otro es un ajuste en **Ajustes → Comida**, con un valor por defecto que sirve sin tocar nada.

**Funciones que se encienden por separado:**

| Función | Quién la usa | Viene encendida en |
|---|---|---|
| Mesas | Restaurantes y pollerías con salón | Restaurante o menú, Pollería |
| Para llevar con número de pedido | Juguerías, cafeterías y pollerías | Los tres rubros |
| Cocina en pantalla | Quien tiene tablet o TV en cocina | Ninguno (se enciende) |
| Comanda impresa | Quien tiene ticketera en cocina | Restaurante o menú, Pollería |
| Menú del día | Menús | Restaurante o menú |
| Recetas y costo por plato | Quien quiere controlar insumos | Ninguno (se enciende) |

**Ajustes con su valor por defecto:**

| Ajuste | Opciones | Por defecto |
|---|---|---|
| Cuándo se descuentan los insumos | Al cobrar · Al mandar a cocina | Al cobrar |
| Dividir la cuenta | Sí · No | Sí |
| Cerrar la caja con cuentas abiertas | Avisar · No permitir | Avisar |
| Pedir nombre en "para llevar" | Nunca · Opcional · Siempre | Opcional |
| Mesas de cada sucursal | Nombre y orden de cada una (Mesa 1, Terraza 2…) | 6 mesas |

**Quién hace qué:** lo decide el dueño en Equipo con permisos.
- `TABLES_SERVE`: tomar pedidos.
- `KITCHEN_VIEW`: ver la cocina.
- El permiso de venta: cobrar.
- Así puede elegir que el mozo cobre o que cobre solo la caja. Se agrega un rol sugerido "Mozo" y otro "Cocina".

## Decisiones tomadas por nosotros (el dueño puede corregirlas)

- **Capacidades nuevas:**
  - `TABLE_SERVICE`: mesas, pedido abierto, cocina y ventas por mozo.
  - `RECIPES`: insumos por plato y costo.
  - Se usa además `COMBOS`, que ya existe, para el menú del día.
  - Las tres son **gratis dentro del rubro**, como `APPOINTMENTS`: son lo que hace que un restaurante elija DARREV. El precio se decide en el piloto ([[project-commercial-model]]).
- **Permisos nuevos:**
  - `TABLES_SERVE`: abrir y sumar a cuentas.
  - `KITCHEN_VIEW`: ver la cocina y marcar "Listo".
  - Cobrar usa el permiso de venta que ya existe. Así un mozo puede tomar pedidos sin tocar la caja.
- **Las mesas necesitan internet:** varias personas comparten la misma cuenta. "Para llevar" con cobro inmediato sigue funcionando sin internet desde la caja normal.
- **Cuándo se descuenta el stock:** es un ajuste. Por defecto, **al cobrar**.
  - **"Al cobrar":** un plato anulado antes de cobrar no descuenta nada. Si ya se cocinó, se registra desde Pérdidas.
  - **"Al mandar a cocina":** al anular un plato enviado se pregunta si se cocinó. Si se cocinó, queda como pérdida; si no, el stock vuelve.
- **Platos con receta:** son productos sin stock propio. No se puede tener receta y stock a la vez.
- **Unidades de los insumos:** se usan las de stock que ya existen (unidad, kg, litro). Los insumos de una receta no pueden ser otro plato con receta: un solo nivel.
- **Cuentas abiertas al cerrar la caja:** es un ajuste. Por defecto, se avisa.
- **Diseño:** se usa el sistema de `.interface-design/system.md`.
  - La pantalla de mesas es una cuadrícula de tarjetas grandes, pensada para el dedo.
  - La cocina es una pantalla de alto contraste para tablet o TV, con tarjetas por ronda en orden de llegada.

## Queda para quien construya

- Esquema exacto (migración V41 en adelante) y nombres de los endpoints.
- Cómo se dibuja el plano de mesas: cuadrícula ordenable, no un dibujo libre.
- Cómo se avisa "Listo" al mozo: con el canal en vivo del Loop 15.
- Pruebas por módulo, y un recorrido en navegador `food-journey.mjs` que vaya de abrir una mesa a cobrar dividido, pasando por cocina.

## Validar en el piloto

- Si dividen la cuenta por platos o en partes iguales.
- Si usan ticketera en cocina.
- Cuántos negocios de comida hay en Huamanga.
- Con el contador: quién califica para el IGV reducido.
