# Investigación: devoluciones, cambios, anulaciones y separados

Hecha el 2026-11-19 para el Loop 8. Las fuentes de blogs y consultoras son orientación; se valida con un abogado y un contador.

## Lo que dicen las fuentes

| Tema | Hallazgo | Fuente |
|---|---|---|
| **Marco** | La Ley 29571, Código de Protección y Defensa del Consumidor, la fiscaliza el Indecopi. Puede ordenar devolver el dinero, reparar o cambiar, y multar | [LP Derecho](https://lpderecho.pe/indecopi-no-aceptar-cambios-ni-devoluciones-constituye-clausula-abusiva/), [Gestión](https://gestion.pe/peru/indecopi-estos-son-los-principales-derechos-de-los-consumidores-noticia/) |
| **"No se aceptan cambios ni devoluciones"** | Excluir de forma absoluta el cambio o la devolución es una cláusula abusiva, también en outlets | [LP Derecho](https://lpderecho.pe/indecopi-ordena-saga-falabella-eliminar-clausula-prohibia-cambios-devoluciones-outlets-res-final-2323-2025-cc2/), [El Peruano](https://elperuano.pe/noticia/274867-indecopi-prohibe-clausulas-que-niegan-devoluciones-sin-condiciones-claras-conoce-el-caso) |
| **Producto defectuoso** | El negocio debe reparar, reemplazar o devolver el dinero | [Perú Gestiona](https://perugestiona.pe/consumidor/devolucion-producto-peru/), [Modelo.pe](https://modelo.pe/blog/producto-defectuoso-en-peru-tus-derechos-2026/) |
| **Arrepentimiento en tienda física** | La ley no obliga a aceptar devoluciones por simple arrepentimiento en tienda física; en compras a distancia hay un plazo para retractarse | [Perú Gestiona](https://perugestiona.pe/consumidor/devolucion-producto-peru/) |
| **Anulación ante SUNAT** | Anular una venta exige que realmente se devuelvan los bienes y el dinero. La nota de crédito distingue anulación, devolución total y devolución por ítem | [SUNAT, Oficio 033-2002](https://www.sunat.gob.pe/legislacion/oficios/2002/oficios/i0332002.htm), [Trámites Perú](https://tramitesperu.com/sunat/notas-credito-debito-electronicas/) |
| **Separados** | No se encontró una norma específica de la venta separada con adelanto. Aplican las reglas generales: condiciones claras y sin cláusulas abusivas | Búsqueda sin resultado específico |

## Lo que ya existe en el proyecto

- Una venta cerrada no se edita (Loop 5, decisión 7).
- El permiso `SALES_VOID` ("anular y devolver ventas") y el límite por rol `VOID_CENTS` ya existen.
- El stock, la caja, la cuenta del cliente y las compras son libros que no se editan: una corrección siempre es un movimiento nuevo.
- La salida de stock por merma ya existe (Loop 4).

## Lo que no se encontró

- Reglas sobre qué pasa con el adelanto de un separado que nadie recoge. Se valida con un abogado.
- Si el ticket de control interno necesita algo especial al devolver. Se valida con el contador, igual que el ticket del Loop 5.
