# Loop 16: facturación electrónica propia

## Objetivo

Que un negocio emita **boletas, facturas y notas de crédito electrónicas** desde la venta, en dos clics y sin pagarle a un proveedor. La plataforma arma, firma y envía cada comprobante directo a SUNAT. Es un extra pagado (`ELECTRONIC_INVOICING`).

Decidido por el dueño el 2026-11-22: "quiero propio, ya no depender de otro" y "arquitectura profesional". Estudio en `docs/notes/einvoice-research.md`, decisión en `docs/decisions/0010-own-electronic-invoicing.md`. Versión al cerrar: `v0.17.0`.

## Cada negocio elige (pedido del dueño, 2026-11-22)

"Otros no quieren facturación electrónica, otros quieren solamente control interno de sus negocios y emprendimientos."

- **Control interno para todos; la facturación se paga aparte** ("control interno; si quieren facturación, se pagará más"). El ticket interno viene en todos los planes y la facturación es un extra con su propio precio, que se fija al lanzar el piloto.
- **Viene apagada.** Un negocio sin el extra no ve nada de SUNAT: ni opciones, ni pasos, ni avisos. Su ticket "CONTROL INTERNO" sigue igual.
- **Quien la enciende decide cómo usarla:** en Ajustes elige qué se emite por defecto al cobrar (ticket interno, boleta o preguntar en cada venta) y puede cambiarlo en cada venta.
- **Si la apaga o deja de pagarla,** sus comprobantes se pueden ver y descargar, pero no se emiten nuevos (regla 7 de la decisión 0009).

## Régimen tributario (pedido del dueño: "hay varios regímenes")

El régimen es un dato del negocio y es parte del control interno, no del extra: los avisos de tope sirven también a quien no factura.

| Régimen | Emite | Tope (datos configurables) | El sistema |
|---|---|---|---|
| Sin RUC | Nada ante SUNAT | — | Solo ticket interno |
| Nuevo RUS | Boletas y tickets, nunca facturas | S/ 8 000 al mes y S/ 96 000 al año en ingresos y compras; categoría 1 hasta S/ 5 000 | Oculta "Factura" y avisa al 80 % del tope y al pasar de categoría |
| RER | Boletas y facturas | S/ 525 000 al año | Aviso al 80 % |
| RMT | Todo | 1 700 UIT al año | Aviso al 80 % |
| General | Todo | — | — |

Fuentes: [SUNAT, Nuevo RUS](https://emprender.sunat.gob.pe/ruc/regimenes-tributarios-mype/nuevo-regimen-unico-simplificado-nuevo-rus), [categorías](https://cpesunat.com/nuevo-rus/), [tabla 2026](https://tramitesperu.com/comparadores/regimenes-tributarios/).

- Los topes, las categorías y la UIT son datos, porque el MEF propone fusionar regímenes.
- Falta confirmar si el Nuevo RUS puede emitir boletas desde un sistema propio; mientras tanto, se queda con el ticket interno.

## Cómo lo vive el negocio ("intuitivo", pedido del dueño)

1. **Sin el extra:** vende como hoy, con su ticket "CONTROL INTERNO", y no ve nada de SUNAT.
2. **Al encenderla:** una guía de 3 pasos con barra de avance:
   - **Tus datos:** el RUC, y el resto se completa solo si se puede.
   - **Tu firma:** el certificado, con un "¿No lo tienes? SUNAT te lo da gratis" y los clics exactos en SOL.
   - **Tu acceso SUNAT:** el usuario SOL secundario, con la explicación de cómo crearlo.
   - Al final, una prueba automática contra el ambiente de pruebas de SUNAT: "Listo para emitir".
3. **Al cobrar:** un selector `Ticket · Boleta · Factura` sobre el botón de cobro.
   - La boleta se cobra directo; si pasa de S/ 700, pide el DNI.
   - La factura pide el RUC y completa el nombre de un cliente conocido.
   - El ticket sale con su QR sin esperar a SUNAT.
4. **Después:** el envío es automático. En Ventas, cada comprobante muestra ✓ Aceptado, ⏳ Enviando o ⚠ Revisar, con qué pasó y qué hacer en palabras simples. Anular o devolver hace sola la baja o la nota de crédito.
5. **Avisos solo cuando importan:** el certificado vence en 30 días, o algo lleva más de un día sin enviarse y el plazo se acerca.

## Criterios de aceptación

| Criterio | Cómo se comprueba |
|---|---|
| Venta con boleta o factura en dos clics, en celular y computadora | Recorrido en navegador |
| Cada comprobante sale firmado y con su QR al momento de cobrar, aunque SUNAT esté caída | Pruebas del servidor |
| Numeración correlativa por serie, sin huecos ni repetidos, también con dos cajas a la vez | Prueba de concurrencia |
| Facturas y notas se envían solas; las boletas van en el resumen diario | Pruebas contra un SUNAT simulado y una corrida en el ambiente de pruebas (beta) |
| Un rechazo nunca se pierde: el dueño ve qué falló y qué hacer antes de que venza el plazo | Pruebas y aviso |
| Anular y devolver generan la baja o la nota de crédito correcta | Pruebas del servidor |
| El certificado y la clave SOL nunca salen del servidor ni quedan en los registros | Prueba y revisión de seguridad |
| Un negocio sin el extra o sin datos completos no ve la opción y el servidor la rechaza | Pruebas |
| El XML coincide con el manual del programador de SUNAT (UBL 2.1) | Pruebas con ejemplos y validación en beta |

## Arquitectura

Módulo nuevo `einvoice`, con la misma forma hexagonal que `sales` y `webhook`, y como módulo de Spring Modulith con sus límites verificados por las pruebas de arquitectura.

```
einvoice/
  domain/        Reglas puras, sin Spring ni base de datos
    Receipt, ReceiptLine, ReceiptKind (01, 03, 07), TaxTreatment (gravado, exonerado, inafecto)
    ReceiptTotals        IGV por línea y total con redondeo de SUNAT
    ReceiptStatus        máquina de estados (abajo)
    IssuerProfile        RUC, razón social, dirección, ubigeo
    TaxIds               validación de RUC (módulo 11) y DNI
    SunatResponse        lectura del código de la constancia (aceptado, observado, rechazado, reintentar)
    Deadlines            plazos como datos
  application/
    ReceiptIssuing       emitir en la misma transacción que la venta
    ReceiptDispatcher    enviar lo pendiente, reintentar, leer la constancia
    DailySummaryUseCases resumen diario de boletas y sus anulaciones
    VoidingUseCases      baja de facturas y nota de crédito desde una devolución
    IssuerSetupUseCases  datos del emisor, certificado, clave SOL y series
    port/
      ReceiptStore             guardar y leer comprobantes (JDBC)
      UblWriter                Receipt → XML UBL 2.1
      ReceiptSigner            firmar el XML con el certificado del negocio
      ElectronicReceiptChannel enviar a la autoridad: sendBill, sendSummary, getStatus
  adapter/
    in/  ReceiptController (REST), EInvoiceSchedule (envío y resumen diario), SaleEventListener
    out/ JdbcReceiptStore, Ubl21Writer, XmlDsigSigner (javax.xml.crypto), SunatSoapChannel (java.net.http)
```

- **Ventas no conoce SUNAT.** Ventas llama a una interfaz pública de `einvoice` (`ReceiptIssuing`) dentro de su transacción. El resto queda oculto en el módulo.
- **Sin librerías nuevas:** XML, firma, ZIP y HTTP vienen con Java 25.
- **El canal es intercambiable:** `SunatSoapChannel` es la única implementación. Un OSE sería otra, sin tocar nada más.

## Diseño antes de programar (las seis preguntas)

**1. Contexto y carga.** Hay dos partes:
- **Emitir:** síncrono, dentro de la venta. Arma y firma el XML en unos 50 ms, sin red. La carga es la de la venta: decenas por minuto en un negocio activo.
- **Enviar:** trabajador asíncrono con reintentos. Las facturas y notas salen al momento y las boletas en el resumen diario. Un barrido por minuto atiende solo a los negocios con pendientes. Llamar a SUNAT tarda de 1 a 10 s y nunca se hace dentro de la venta.

**2. Datos** (en la base de cada negocio):
- `einvoice_issuer`: RUC, razón social, nombre comercial, dirección, ubigeo, ambiente (`TEST` o `PRODUCTION`), usuario SOL secundario, clave SOL y certificado cifrados con `SecretSealer`, vencimiento del certificado.
- `einvoice_series`: sucursal, tipo y serie (`B001`, `F001`, `BC01`, `FC01`), último número. Con `UNIQUE (kind, series)` y `CHECK` del formato.
- `einvoice_receipt`: venta o devolución de origen, tipo, serie, número, cliente (tipo y número de documento, nombre), montos, estado, intentos, siguiente intento, último código de SUNAT, XML firmado, resumen de la firma y CDR (comprimidos). Con `UNIQUE (kind, series, number)` y `UNIQUE (source_type, source_id, kind)`: una venta no tiene dos boletas.
- `einvoice_receipt_line`: copia de cada línea con su tratamiento de IGV y la unidad de SUNAT.
- `einvoice_batch`: resumen diario (RC) o baja (RA), con fecha, correlativo del día, ticket, estado y comprobantes incluidos.
- En `product`: tratamiento de IGV (gravado por defecto) y unidad de SUNAT (`NIU` para bienes y `ZZ` para servicios por defecto).
- **Invariantes en la base:** total = gravado + exonerado + inafecto + IGV; números > 0; un comprobante enviado nunca cambia su XML (desencadenante que lo bloquea); los estados solo avanzan.

**Estados:** `SIGNED → SENT → ACCEPTED | OBSERVED | REJECTED`. Además, `VOID_REQUESTED → VOIDED`. Las boletas pasan por `IN_SUMMARY`. Un error de envío (códigos 0100 a 1999, caída o tiempo agotado) mantiene el comprobante en `SIGNED` y lo reintenta.

**3. Fallas.**

| Falla | Qué hace el sistema |
|---|---|
| SUNAT caída o tiempo agotado | No se sabe si llegó. Antes de reenviar una factura se consulta su estado; el resumen se consulta por su ticket. Se reintenta a 1, 5 y 30 minutos, a 2 horas y luego cada 6 horas |
| Rechazo (2000 a 3999) | El número queda usado. Aviso al dueño con el motivo en palabras simples y la acción sugerida (emitir otra con datos corregidos) |
| Observado (4000 en adelante) | Es válido; se guarda la observación |
| Certificado vencido o clave SOL errónea | La opción se apaga en la venta y llega aviso al dueño. El certificado avisa 30 días antes de vencer |
| Plazo cerca de vencer con pendientes | Aviso 24 horas antes |
| Datos inválidos (RUC mal escrito, factura sin RUC, boleta de más de S/ 700 sin documento) | Se rechaza en el servidor antes de cobrar, con un código estable |

**Seguridad:**
- El certificado y la clave se cifran ligados a su negocio, nunca se devuelven y nunca se registran.
- El XML se escribe con la API de Java, nunca concatenando texto, y sin entidades externas.
- El canal solo habla con las direcciones fijas de SUNAT (nada de direcciones elegidas por el usuario) y con TLS verificado.

**4. Permisos.**
- Configurar el emisor, el certificado y las series: `BUSINESS_CONFIGURE`.
- Elegir boleta o factura al vender: el permiso de venta actual.
- Anular o emitir una nota: los mismos permisos de anulación y devolución que ya existen.
- Ver comprobantes y rechazos: los permisos de Ventas.
- Todo queda limitado a las sucursales que la persona puede ver y pasa por la auditoría.

**5. Repetición y concurrencia.**
- El número se toma con `UPDATE … SET last_number = last_number + 1 RETURNING` en la misma transacción que la venta: dos cajas nunca toman el mismo y, si la venta se deshace, el número vuelve.
- La venta ya usa una llave de idempotencia, así que un reintento del navegador no emite dos comprobantes (lo asegura además `UNIQUE (source_type, source_id, kind)`).
- El trabajador toma cada pendiente con `FOR UPDATE SKIP LOCKED`, así que dos instancias no envían lo mismo.
- El resumen del día usa un correlativo único por fecha.

**6. Lo que se mide.**
- Registros de cada envío con el tipo, la serie y el número, el código de SUNAT y la duración, sin datos personales ni XML.
- Métricas: enviados, aceptados, rechazados, reintentos, pendientes por antigüedad y tiempo de respuesta de SUNAT.
- El panel interno muestra a los negocios con pendientes cerca del plazo.
- Hay una prueba de salud que dice si la conexión con SUNAT responde.

## Seguridad adicional (pregunta del dueño, 2026-11-22)

Además de lo que ya da la plataforma (todo cerrado por defecto, base por negocio, permisos por rol y sucursal, CSRF, límite de pedidos, dos pasos, auditoría e idempotencia):

1. **Volver a confirmar la identidad** (contraseña o código de dos pasos) antes de cambiar el certificado o la clave SOL.
2. **Aviso a todos los dueños** cuando cambie el certificado o la clave SOL, o cuando se active la emisión real.
3. **"Probar con SUNAT" limitado** a una vez cada 30 segundos por negocio.
4. **Descargas de XML y constancias** solo con permiso de Ventas y dentro de las sucursales visibles.
5. **Al cerrar:** revisión de seguridad completa y prueba de cada ruta sin sesión, con otro negocio, con otro rol y con datos basura.

## Entregas

| # | Entrega | Contenido |
|---|---|---|
| 1 | Dominio | Montos e IGV, validación de RUC y DNI, estados, lectura de respuestas y plazos, con pruebas puras |
| 2 | XML y firma | Escritor UBL 2.1 de boleta, factura y nota de crédito, firma XMLDSig con un certificado de prueba, ZIP y QR |
| 3 | Datos y emisión | Migración, emisor, series, certificado cifrado y emisión en la transacción de la venta |
| 4 | Envío | Canal SOAP de SUNAT, trabajador con reintentos, constancia y avisos; pruebas contra un SUNAT simulado y una corrida en beta |
| 5 | Resumen diario y bajas | Resumen de boletas (RC), comunicación de baja (RA), anulación de boletas y nota de crédito desde una devolución |
| 6 | Pantallas | Ajustes → Facturación electrónica (guía paso a paso para el certificado y la clave SOL), boleta o factura en la venta, ticket con QR y lista de comprobantes con su estado |
| 7 | Cierre | `quality.cmd`, recorrido en navegador, revisión de código y de seguridad, `v0.17.0` |

## Decisiones y pendientes de la entrega 5 (2026-11-22)

- **Anular o devolver una venta con comprobante emite una nota de crédito** en la misma transacción. El motivo es 01 si se anula, 06 si se devuelve todo y 07 si se devuelve una parte. Es un solo camino, válido para boletas y facturas. La comunicación de baja (RA) queda para después.
- Si el negocio apagó la facturación o su configuración falla, la devolución igual se registra y la nota queda pendiente para el dueño.
- **Resumen diario:** reúne las boletas de los días ya cerrados, hasta 500 por resumen y un día por resumen. La nota de una boleta espera a que esa boleta sea aceptada. Si un resumen es rechazado, sus boletas vuelven a esperar; al tercer rechazo se dan por rechazadas y se avisa al dueño.
- **Probado en SUNAT beta:** el resumen pasó la validación inicial y recibió su ticket, después de agregar la tasa en cada línea (error 2992). La consulta del ticket en beta falla del lado de SUNAT (`Server.200`, "Failed to establish a backside connection"). **Pendiente:** repetir `SunatBetaCheck#sunatAcceptsOurDailySummary` cuando ese servicio responda.
- **Resuelto:**
  - **Tasa de IGV:** el negocio elige un plan, "General" o "MYPE restaurante u hotel". La tasa sale por año: 10.5 % en 2026, 15 % en 2027 y 18 % después. Un comprobante no mezcla tasas y guarda la suya para el resumen.
  - **Bolsas (ICBPER):** S/ 0.50 por bolsa, que sale del precio antes del IGV. El producto se marca en `PUT /products/{id}/tax`. **SUNAT beta aceptó una factura con bolsas (código 0).**

## Qué puede fallar (pregunta del dueño, 2026-11-22)

**Corregido en el código:**
- **Revisión diaria por negocio, con avisos como máximo una vez al día:**
  - Cierra como rechazadas las notas de crédito cuyo comprobante original rechazó SUNAT.
  - Avisa de los documentos cuyo plazo vence hoy o mañana.
  - Avisa del certificado que vence en 30 días o menos.
- **Devolución sin nota de crédito:** si la facturación está apagada o mal configurada, se avisa a los dueños.

**Se valida con el piloto o con expertos:**
- Emitir en producción con un RUC real.
- Que el usuario SOL secundario tenga el permiso de envío de comprobantes.
- La respuesta final del resumen en beta.
- Los plazos según el texto de la norma, revisados por un contador.
- Homologación y Nuevo RUS.
- La tasa reducida en el resumen.
- Ubigeo y datos del negocio. La prueba con SUNAT los detecta antes de emitir.
- El código 1033, que se toma como aceptado.
- El límite de pruebas, que hoy se cuenta por servidor.

**Operación:**
- Respaldo seguro de la llave que cifra los certificados.
- Cuántos años se guardan los XML y las constancias, y cómo se descargan.
- El QR en una ticketera real.

## Revisión de seguridad del cierre (2026-11-22)

Revisión hecha a mano sobre los 72 archivos de la rama. `/security-review` necesita un repositorio remoto y este proyecto solo es local.

| Tema | Resultado |
|---|---|
| Permisos de cada ruta nueva | Configurar el negocio (`BUSINESS_CONFIGURE`) para datos, certificado, clave SOL, prueba y paso a producción; gestionar productos para el impuesto de un producto; vender o ver reportes en esa sucursal para la disponibilidad y la lista del día |
| Secretos | Certificado, su contraseña y clave SOL cifrados con un contexto por negocio. Nunca vuelven en una respuesta (hay prueba) ni salen en los registros (`Access.toString` los oculta) |
| Cambiar secretos | Pide de nuevo la contraseña, y el código de dos pasos si está activo. Los fallos cuentan para el bloqueo del inicio de sesión. Se avisa a todos los dueños |
| Extra pagado | El negocio no puede encenderlo. `PaidExtras` solo lo usa la plataforma |
| XML | Se arma con DOM, sin concatenar texto (hay prueba de inyección). Las respuestas de SUNAT se leen sin DOCTYPE ni entidades externas (hay prueba de XXE) |
| Llamadas a SUNAT | Direcciones fijas por configuración, sin redirecciones, TLS verificado, tope de 2 MB por respuesta y tiempo máximo de espera |
| Abuso | Una prueba con SUNAT cada 30 segundos por negocio. El certificado pesa como máximo 64 KB y Java limita el costo de abrir un PKCS12 |
| Comprobantes | No se pueden cambiar ni borrar (desencadenante en la base de datos), sus estados solo avanzan y la numeración no tiene huecos (probada con 8 cobros a la vez) |
| Herramienta local `/local/**` | Vive en el código de pruebas y nunca se empaqueta. Solo abre en el servidor local y solo responde a este mismo equipo |
| Entorno local | Nunca envía al SUNAT real: las dos direcciones apuntan al ambiente de pruebas |

**Riesgos que quedan:**
- El límite de pruebas se cuenta en la memoria de cada servidor.
- Una factura vendida sin internet y sincronizada después de 3 días llega tarde a SUNAT. La revisión diaria avisa, pero no lo evita.

## Revisión de buenas prácticas (pregunta del dueño, 2026-11-22)

**Se cumple y se verifica solo con `quality.cmd`:** arquitectura hexagonal, límites entre módulos (Spring Modulith), contrato de la API, cobertura mínima (90 % de líneas y 75 % de ramas), lint, tipos y auditoría de dependencias.

**Deuda que se limpia antes de cerrar `v0.17.0`, sin cambiar el comportamiento:**
1. Separar `EInvoiceSetupUseCases` en configuración, impuestos de producto y consultas.
2. Separar `ReceiptDispatcher` en envío uno por uno, resumen diario y revisión diaria.
3. Cambiar los nombres completos escritos dentro del código por `import`.
4. Un canal falso compartido en las pruebas, con las pruebas separadas por tema.
5. `PaidExtras` con un tipo propio de la interfaz pública.

**Queda para después:**
- El límite de pruebas con SUNAT guardado en la base de datos.
- Las tasas por año en la configuración de la plataforma, junto con el panel interno.

## Fuera de este loop

- Guías de remisión electrónicas (otra API de SUNAT con OAuth).
- Notas de débito, retenciones, percepciones, detracciones y exportación.
- Moneda distinta al sol.
- Impuesto a las bolsas plásticas (ICBPER): va en la entrega siguiente, porque las bodegas lo necesitan.
- Venta sin internet con boleta: por ahora la venta sin conexión da un ticket interno y la boleta se emite al sincronizar.
- Registrarnos como PSE.
