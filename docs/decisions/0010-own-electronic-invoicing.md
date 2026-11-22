# 0010. Facturación electrónica propia, directo a SUNAT

**Estado:** aceptada · 2026-11-22

## Contexto

La facturación electrónica es un extra pagado. Se puede emitir con un proveedor autorizado (PSE u OSE) o desde el sistema propio del negocio (SEE del Contribuyente). El dueño de la plataforma pidió no depender de otro. El estudio está en `docs/notes/einvoice-research.md`.

## Decisión

1. La plataforma arma el XML UBL 2.1, lo firma con el certificado del propio negocio y lo envía a los servicios de SUNAT. No se usa ningún PSE ni OSE de terceros.
2. Cada negocio emite como sí mismo: con su RUC, su usuario SOL secundario y su certificado. La plataforma nunca firma con un certificado propio.
3. El certificado y la clave SOL se guardan cifrados con `SecretSealer` en la base del negocio y nunca se muestran ni se devuelven al navegador.
4. El envío pasa por una pieza (`ElectronicReceiptChannel`) con una sola implementación, la de SUNAT. Si un día se necesita un OSE, por ejemplo para un cliente de más de 300 UIT, se agrega otra sin tocar ventas ni pantallas.
5. La numeración de cada serie es correlativa y sin huecos, y se asigna en la misma transacción que la venta. Un comprobante nunca se borra: se anula, se da de baja o se corrige con una nota de crédito.
6. Los plazos y las tasas son datos configurables, no constantes del código.
7. No se usan librerías nuevas: firma, ZIP, XML y HTTP vienen con Java 25.

## Consecuencias

- Costo por documento: cero. El precio del extra es casi todo margen.
- Nos toca seguir los cambios de formato de SUNAT. Se cubren con pruebas contra el ambiente de pruebas (beta).
- Un rechazo o una caída de SUNAT no frena la venta: el comprobante queda en cola y se reintenta, y el dueño ve qué falta antes de que venza el plazo.
- Registrarnos como PSE sigue siendo posible más adelante, con Régimen General, ISO 27001 y capital mínimo.
