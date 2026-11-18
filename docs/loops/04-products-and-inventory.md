# Loop 4: productos e inventario

## Objetivo

Que cualquier negocio registre lo que vende y sepa cuánto tiene, cuánto vale, qué se acaba y qué está por vencer, sin que el stock pueda alterarse sin dejar rastro.

## Análisis por rubro

El rubro no limita lo que se vende. Cada necesidad se resolvió como una capacidad que cualquier negocio puede activar.

| Rubro | Cómo vende | Qué necesita controlar | Capacidades |
|---|---|---|---|
| **Bodega y minimarket** | Unidad, kilo, cuarto, pack | Vencimientos, productos sueltos, stock bajo | Presentaciones, peso, vencimiento |
| **Botica** | Pastilla, blíster, caja | Lote, vencimiento, venta con receta | Presentaciones, vencimiento, receta |
| **Celulares** | Unidad identificada | IMEI, garantía, reparaciones | Serie, garantía, servicios |
| **Repuestos** | Unidad, litro a granel | A qué vehículo le sirve, garantía, baterías con serie | Compatibilidad, garantía, serie, peso |
| **Ropa y calzado** | Por talla y color | Stock por variante | Variantes |
| **Ferretería y construcción** | Unidad, kilo, metro, caja | Fracciones y presentaciones | Peso, presentaciones |
| **Electrodomésticos** | Unidad identificada | Serie y garantía | Serie, garantía |
| **Barbería, spa y lavandería** | Servicio y producto | Servicios sin stock, productos con stock | Servicios, comisiones |

Restaurantes, hospedajes, canchas y transporte necesitan mesas, habitaciones y reservas. Quedan para sus propios loops.

## Normas revisadas

| Tema | Qué se tomó en cuenta | Estado |
|---|---|---|
| **Inventario tributario (SUNAT)** | Los libros de inventario permanente dependen de los ingresos del negocio. El historial guarda cantidad, costo y saldo | Falta validar con un contador |
| **Unidades de medida (SUNAT)** | El catálogo 03 usa códigos internacionales. Las unidades se podrán traducir al llegar la facturación | Se revisa en la facturación |
| **Celulares (OSIPTEL)** | Los equipos deben estar en la lista blanca de RENTESEG antes de venderse. El sistema valida el IMEI, pero no consulta esa lista | Advertir en el piloto de celulares |
| **Boticas (DIGEMID)** | Se controlan lote, vencimiento y receta. No se encontró el texto completo del manual de almacenamiento | Falta revisión de un químico farmacéutico |

## Decisiones

1. **El stock nunca se escribe directamente.** Cada cambio es un movimiento que no se puede editar ni borrar.
2. **Cantidad en milésimas y dinero en céntimos.** Un cuarto de kilo no acumula errores de redondeo.
3. **Costo promedio por lote.** Cada salida se lleva su parte del valor y no se crea ni se pierde un céntimo.
4. **Sale primero lo que vence primero**, salvo que la persona elija un lote.
5. **El aviso de vencimiento es configurable** por negocio.
6. **El costo solo lo ve quien tiene permiso.**
7. **Un reintento no duplica** productos ni movimientos.

## Criterios para cerrar este loop

| Criterio | Cómo se comprueba |
|---|---|
| Crear, editar, archivar y buscar productos | Pruebas del servidor y recorrido en navegador |
| Presentaciones, variantes, lotes, series e IMEI | Pruebas del servidor y recorrido en navegador |
| Entradas, salidas y conteo físico | Pruebas del servidor y recorrido en navegador |
| El saldo siempre coincide con los movimientos | Prueba automática |
| Salidas simultáneas nunca dejan stock negativo | Prueba de concurrencia |
| El historial no se puede alterar | La base de datos rechaza editar o borrar |
| Permisos, límites y costos ocultos | Pruebas por rol |
| Un negocio no ve los productos de otro | Prueba de aislamiento |

## Pendiente

- Conectar la pantalla de venta con estos productos: Loop 5.
- Descontar el stock al vender y decidir si se permite vender sin stock: Loop 5.
- Compras completas con proveedores: Loop 7.
- Transferencias entre sucursales y varios almacenes por sucursal.
- Importar productos desde Excel: Loop 12.
- Probar con negocios reales y validar las normas con un contador y un químico farmacéutico.
