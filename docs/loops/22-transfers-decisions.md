# Loop 22: decisiones tomadas al construir

Copiado del registro de ejecución del plan (`docs/loops/22-transfers-plan.md`) al cerrar `v0.24.0`. Cada línea dice qué se decidió, por qué y qué cuesta si estuvo mal.

- Task 1b: Ruling: se agrega 'Sucursales y su cupo' (crear y renombrar sucursales; cupo desde /panel, 1 incluida) — no existía forma de crear una segunda sucursal y sin eso los traspasos no sirven; sigue el modelo comercial (capacidad pagada, configurable en el panel) — un loop más largo; el precio del cupo lo fija el dueño con el piloto.
- Task 1b: Ruling: el cupo vive en la base de cada negocio (business_capacity) y el panel lo cambia por la interfaz pública team.BranchCapacity — igual que los extras, que también viven en el negocio — ninguno.
- Task 1b: Ruling: los negocios que ya tenían más de una sucursal (solo en pruebas) conservan todas: el cupo inicial es el mayor entre 1 y las que ya tienen — no romper datos — ninguno.
- Task 2: Ruling: la pieza común se llama StockMoves (take, put, release), no StockOut — también pone y quita por unidad — ninguno.
- Task 2: Ruling: cada línea del traspaso usa su propio id como operación de sus movimientos TRANSFER_OUT y como source_operation_id de su TRANSFER_IN — así lotsTakenBy da los lotes de esa línea aunque dos líneas tengan la misma variante — ninguno.
- Task 2: Ruling: TransferRules.baseQuantity repite las 8 líneas de SaleRules.baseQuantity — inventory no puede depender de sales (sales ya depende de inventory) — dos copias de la misma regla.
- Task 2: Ruling: recibir (y "Enviado y recibido") se escribió en esta tarea con el envío; sus pruebas van en la tarea 3, junto con cancellingReceivedIsConflict — comparten el mismo código — ninguno.
- Task 6: Ruling: los botones de impresión pasan a components/ui/print-buttons.tsx (los usan la proforma y el traslado) — el sistema de diseño prohíbe copiar código entre pantallas — ninguno.
- Task 6: Ruling: la lista pide todos los traspasos (hasta 100) y separa en pantalla 'Por recibir', 'En camino' e 'Historial' — una sola consulta — con más de 100, los más viejos no se ven.
- Task 7: Ruling: stock-grid.tsx no se tocó — la cuadrícula lee variants[].stock de la ficha, que ya viene filtrada por la sucursal elegida — ninguno.
- Task 8: Ruling: el recorrido sube el cupo con el atajo local /local/businesses/{id}/branches/{n} (código de pruebas, igual que el de extras) — el panel pide operador con dos pasos y tiene su propio recorrido — no se prueba en navegador el campo del panel.
- Final review: self-review (sin subagente: las normas de la sesión piden no lanzar agentes sin pedido del usuario).
- Final: seguridad — recibir en una sucursal ajena por su id: 403 (managerOfAnotherBranchCannotReceive); ver un traspaso de sucursales ajenas: 404 (transferOfOtherBranchesIsNotFound); recibir dos veces: FOR UPDATE + estado IN_TRANSIT → TRANSFER_CLOSED (receivingTwiceIsConflict); mandar más de lo que hay: INSUFFICIENT_STOCK sin faltante permitido (cannotSendMoreThanStock); el costo total no cambia al recibir completo (transferKeepsTotalValue); la ficha por sucursal solo acepta sucursales visibles (productDetailByBranch); el cupo lo cambia solo un operador (operatorSetsBranches) y dos altas a la vez no pasan el cupo (FOR UPDATE sobre business_capacity).
- Final: minor (deferred): la pérdida de un producto sin seguimiento se valora al costo promedio del destino, no al costo con que salió del origen (difiere si el destino ya tenía stock a otro costo).
- Final: minor (deferred): la lista de traspasos corta en 100 antes de filtrar por sucursal visible.
- Final: minor (deferred): en Traspasos, el filtro "Cerrados" y los demás estados filtran en pantalla sobre los mismos 100 traspasos.
