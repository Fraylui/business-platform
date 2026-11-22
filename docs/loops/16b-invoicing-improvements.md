# Loop 16b: lo que falta mejorar en la facturación

Escrito el 2026-11-22, al cerrar `v0.17.0`, a pedido del dueño ("continúa lo que falta mejorar"). Versión al cerrar: `v0.18.0`.

## En orden de importancia

| # | Mejora | Por qué | Para quién |
|---|---|---|---|
| 1 | **Factura a crédito con cuotas** | Hoy una venta fiada con factura dice "Contado", y eso **no cumple la norma**: una factura a crédito debe decir "Crédito", el monto pendiente y cada cuota con su fecha | Quien factura y fía |
| 2 | **Cliente conectado al comprobante** | Hoy el RUC y el nombre se escriben a mano en cada venta, con un solo campo "Nombre" que rompe `rule-separate-fields.md` | Quien factura |
| 3 | **Datos del cliente obligatorios por negocio** | Cada negocio decide qué pide y cuándo (Nunca, Al fiar, Al facturar o Siempre); la ley solo agrega lo suyo | Todos, también los de solo control interno |
| 4 | **Descargar el XML y la constancia** | El negocio debe conservarlos y su contador los pide | Quien factura |
| 5 | **Detracciones** | Los servicios facturados por más de S/ 700 (talleres, mantenimiento, transporte) llevan leyenda, porcentaje y la cuenta del Banco de la Nación | Talleres y servicios técnicos |
| 6 | **RUC completado solo** | Escribir el RUC y que aparezca la razón social, desde el padrón reducido de RUC que SUNAT publica gratis | Quien factura |

## Diseño por mejora

### 1. Factura a crédito (hecho el 2026-11-22)

**Hecho:**
- La migración V33 agrega el plazo por negocio (`credit_days`, 15 días por defecto) y el crédito de cada comprobante.
- El XML lleva "Credito", el monto pendiente y `Cuota001` con su fecha.
- El ticket dice "Forma de pago: Crédito" y muestra la cuota con su fecha de vencimiento.
- **SUNAT beta la aceptó con código 0** (`SunatBetaCheck#sunatAcceptsAnInvoiceOnCredit`).


- Si en la venta queda algo fiado y se emite una factura, el XML lleva `PaymentTerms` con `FormaPago` igual a `Credito` y el monto pendiente, más una cuota (`Cuota001`) con su monto y su fecha de pago.
- **La fecha la elige quien vende**, con un valor por defecto que el negocio configura (por ejemplo, 15 días). Más de una cuota queda para después.
- Las boletas no cambian: la forma de pago solo se exige en facturas.
- Se valida en el ambiente de pruebas de SUNAT antes de darla por terminada.

### 2 y 3. El cliente en el comprobante, y qué datos se piden (hecho el 2026-11-22)

**Hecho:**
- **Migración V34:** dirección del cliente y la tabla `customer_requirement`, donde cada dato (celular, documento y dirección) se pide Nunca, Al fiar, Al facturar o Siempre.
- **El servidor revisa las reglas** al guardar, al fiar y al facturar, y dice en palabras simples qué falta.
- **`CustomerDirectory`** arma el comprobante desde la ficha del cliente: nombres y apellidos separados en la ficha, y nombre completo o razón social en el comprobante.
- **Una venta fiada nombra a quien debe.**
- **En la caja**, el selector "Elegir cliente" busca o crea, con el formulario de cliente compartido. Ya no hay nombres escritos a mano.
- **El ajuste "Datos del cliente"** en Ajustes muestra "Al facturar" y el candado de la ley solo a quien factura.
- Recorrido en navegador: 17 de 17.


- **En la caja:** al elegir Boleta o Factura, un buscador de Clientes por nombre, DNI o RUC. Si el cliente es nuevo, se crea ahí mismo con nombres y apellidos separados, o con razón social si es empresa.
- **En Ajustes → Clientes:** cada dato tiene un "cuándo": Nunca, Al fiar, Al facturar o Siempre.
  - Para un negocio de solo control interno no aparece nada de SUNAT, y solo el nombre al fiar es fijo.
  - Con facturación se agregan el candado "Por ley" y la opción "Al facturar".
- **El comprobante guarda una copia de los datos del cliente**, así cambiar al cliente después no altera un comprobante ya emitido.

### 4. Descargas (hecho el 2026-11-22)

**Hecho:**
- `GET /einvoice/receipts/{id}/xml` y `/constancy`, con el nombre que usa SUNAT.
- Permiso de Ventas o Reportes en la sucursal del comprobante. Si es de otra sucursal, responde como si no existiera.
- Cabecera `nosniff`.
- Enlaces "XML" y "Constancia de SUNAT" en Ventas.


- Desde la lista de comprobantes de Ventas se pueden bajar el XML firmado y la constancia (CDR), con permiso de Ventas en esa sucursal.

### 5. Detracciones

- El producto o servicio lleva su código de detracción.
- El negocio registra su cuenta del Banco de la Nación.
- Una factura de servicios por más de S/ 700 lleva la leyenda, el porcentaje y el monto. Los porcentajes se guardan como datos.
- **Antes de construirla:** confirmar los códigos vigentes con el contador, porque varían entre fuentes (`docs/notes/sunat-obligations-research.md`).

### 6. RUC completado solo (hecho el 2026-11-22)

**Hecho:**
- **Módulo `taxregistry`:**
  - El padrón de SUNAT se guarda en la base central, en una tabla sin registro de cambios (`ruc_registry`) y solo con los RUC activos.
  - Se recarga cada domingo a las 03:00, y también al arrancar si la tabla está vacía.
  - La descarga se lee en flujo como ISO-8859-1 y se carga de 5 000 filas por sentencia.
  - El padrón vivo se cambia por el nuevo de golpe, y solo si la carga parece completa: al menos un millón de RUC.
- **`GET /ruc/{ruc}`** y la ficha del cliente completan la razón social y la dirección, o avisan si el RUC no está activo.
- **Apagado** en las pruebas y en la laptop (`platform.ruc-registry.enabled`). Estudio en `docs/notes/ruc-registry-research.md`.


- SUNAT publica cada día el padrón reducido de RUC. La plataforma lo baja a la base central y se consulta sin depender de nadie.
- **Antes de construirlo:** investigar su tamaño, cada cuánto se actualiza y su formato.
- Para el DNI no hay un servicio oficial gratuito; queda fuera.

## Criterios de aceptación

- Pruebas del servidor y del frontend para cada mejora.
- Una factura a crédito aceptada por el ambiente de pruebas de SUNAT.
- El recorrido `invoicing-journey.mjs`, ampliado con fiado y factura y con un cliente nuevo creado desde la caja.
- `quality.cmd` en verde, cobertura de ramas de 75 % o más, y revisión de código y de seguridad.
