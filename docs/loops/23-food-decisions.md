# Loop 23: decisiones tomadas al construir

Cada línea dice qué se decidió, por qué y qué cuesta si estuvo mal. El diseño está en `docs/loops/23-food.md`.

## Orden y forma

- **Orden del plan:** la tarea 4 (menú del día) se hizo después de la cuenta y el cobro (tareas 5 y 6). El menú se monta sobre la cuenta y la caja ya hechas, así no hubo que tocar la venta dos veces. Costo: ninguno.
- **Cada pieza es una función que se enciende por separado,** y cada regla variable es un ajuste. Lo pidió el dueño el 2026-12-01: "ellos toman lo que necesitan, lo modifican como lo necesitan".

## Funciones y roles

- **Roles Mozo y Cocina:**
  - Todo negocio nuevo los recibe, aunque no sea de comida, porque los roles salen de las mismas plantillas para todos.
  - A los negocios que ya existían se los agrega la migración V41, salvo que ya tengan un rol propio con ese nombre.
  - Costo: dos roles de más en negocios que no son de comida.

## Mesas y cuenta

- **Las mesas se crean la primera vez que alguien las mira** (Mesa 1 a Mesa 6). Así el módulo de rubros no tiene que conocer las mesas. Costo: ninguno.
- **"Por cobrar"** es una cuenta con platos abiertos que la cocina ya terminó. No existe un botón "pedir la cuenta". Costo: si piden la cuenta antes de que salga todo, la mesa sigue como "Ocupada".
- **Anular un plato que la cocina ya marcó "Listo"** exige el permiso de anular ventas. Antes de eso, el mozo puede anularlo solo.
- **Plato anulado ya cocinado:**
  - Su stock queda descontado, y el plato queda en la cuenta con su motivo y la marca "cocinado".
  - **Hecho el 2026-12-15:** sale del stock como pérdida y aparece en Pérdidas de Reportes. Si la cocina ya lo había descontado como venta, esa salida se devuelve y se registra la pérdida; si aún no se había descontado, se descuenta ahora como pérdida. En el kárdex queda el rastro completo.
- **Una cuenta vacía se cancela** con "Cancelar cuenta" (hecho el 2026-12-15). Solo se puede si no tiene platos; la mesa queda libre y la cuenta queda anulada.

## Cobro

- **El cobro usa `recordAgreed`,** el mismo camino de las citas y las órdenes de trabajo. Se le sumaron:
  - El comprobante (boleta o factura).
  - La operación de stock ya tomada en cocina, guardada en `sale_line_stock_operation`. Va en una tabla aparte porque `sale_line` no admite cambios.
- **Precio de cada plato:** el de la carta al momento de pedirlo. Todavía no se aplica el precio por tipo de cliente (mayoristas) en las mesas. Costo: un mayorista que come en el local paga el precio normal.

## Menú del día

- **El menú es un servicio con precio.** Las opciones elegidas van a la cuenta como líneas a S/ 0, bajo el menú: así la cocina ve qué preparar.
- **El comprobante muestra solo el menú.** Una línea a S/ 0 obligaría a declararla a SUNAT como operación gratuita. El stock de cada opción se descuenta aparte, al cobrar, bajo el número de la venta.
- **Costo de esa decisión:**
  - ~~El costo del menú en la venta no suma el de sus opciones~~. Hecho el 2026-12-15: el costo del menú suma el de sus opciones, y sus insumos salen del stock con la venta.
  - Devolver un menú no repone sus opciones al stock.
  - El menú se vende desde Mesas, también "para llevar", y no desde la caja normal.

## Recetas

- **Los insumos se bloquean siempre en el mismo orden,** para que dos ventas a la vez no se esperen entre sí.
- **La devolución de un plato con receta** usa la receta vigente, pero nunca repone más de lo que la venta tomó de cada insumo.
- **La caja muestra cuántos platos alcanzan** con los insumos de la sucursal: manda el insumo que se acaba primero.
- **Un plato con receta no recibe stock** (hecho el 2026-12-15): compras, ingresos y conteos con cantidad se rechazan con un aviso que pide registrar la compra en cada insumo. Un conteo en cero sí pasa, para que una toma de inventario no se trabe.

## Agotado hoy

- **Un plato "Agotado hoy" sale de la búsqueda del catálogo de la sucursal** (caja y mesas) y no se puede pedir en las mesas. Al día siguiente vuelve solo.

## IGV de restaurantes

- **La tasa reducida ya existía** (`IgvPlan.MYPE_REDUCED`). Ajustes → Comida solo explica la tasa y pide confirmarla con el contador.
