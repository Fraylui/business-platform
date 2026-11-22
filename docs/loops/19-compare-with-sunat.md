# Loop 19: Comparar con SUNAT (SIRE)

## Objetivo

Que el negocio descubra en minutos las diferencias entre lo que registró en el sistema y lo que SUNAT tiene a su nombre en el SIRE:
- **Compras (RCE):**
  - **facturas a tu RUC que no registraste:** un gasto olvidado o una factura que no es tuya;
  - **compras que registraste y SUNAT no tiene:** no te darán el crédito del IGV;
  - **montos distintos.**
- **Ventas (RVIE):** comprobantes emitidos que SUNAT no tiene, comprobantes que SUNAT tiene y el sistema no, y montos distintos.

Investigación: `docs/notes/sire-research.md`. Versión al cerrar: `v0.21.0`.

## Decisiones

- **El dueño o su contador sube el archivo** que descarga del portal SIRE (decisión del usuario, 2026-11-22). Sin conexión por API: la API no tiene ambiente de pruebas y obligaría a cada negocio a crear credenciales y darnos su clave SOL.
- **Es un extra pagado** (`SUNAT_CHECK`), como todo lo de SUNAT. Lo activa el panel interno.
- **Solo negocios con RUC en RER, MYPE Tributario o General.** El Nuevo RUS no lleva estos registros.
- **El archivo no se guarda:** se lee, se compara y se descarta. No se guardan datos de proveedores ajenos.

## El archivo

- **TXT** de la propuesta, o **ZIP** con uno o varios TXT, descargado del portal SIRE.
- Campos separados por `|`, con o sin fila de títulos, en UTF-8 o Windows-1252.
- **RCE** (campos que se usan):

  | Campo | Contenido |
  |---|---|
  | 1 | RUC |
  | 3 | Periodo |
  | 5 | Fecha |
  | 7 | Tipo |
  | 8 | Serie |
  | 10 | Número |
  | 13 | RUC del proveedor |
  | 14 | Razón social |
  | 16, 18 y 20 | IGV |
  | 25 | Total |
  | 26 | Moneda |

- **RVIE** (campos que se usan):

  | Campo | Contenido |
  |---|---|
  | 1 | RUC |
  | 3 | Periodo |
  | 5 | Fecha |
  | 7 | Tipo |
  | 8 | Serie |
  | 9 | Número |
  | 12 | Documento del cliente |
  | 13 | Nombre del cliente |
  | 17 y 18 | IGV |
  | 26 | Total |
  | 27 | Moneda |

- El tipo de registro se reconoce por los títulos o por el nombre del archivo: `LE…0804…` es RCE y `LE…1404…` es RVIE.
- **Riesgo:** las posiciones vienen del formato oficial y de un lector público que aún no se probó con un archivo real. Hay que confirmarlas con el primer archivo real de un cliente piloto. El lector rechaza con un mensaje claro lo que no entiende; nunca adivina.

## Reglas de comparación

- **Clave:** tipo + serie + número (sin ceros a la izquierda) y, en compras, también el RUC del proveedor.
- **Monto distinto:** el total difiere en más de S/ 0.10. Solo se comparan montos en soles; los de otra moneda se marcan aparte.
- **Ventas:** se comparan los comprobantes electrónicos del sistema (facturas, boletas y notas de crédito), sin los rechazados ni los anulados.
- **Compras:** se comparan las compras con factura o boleta y número registrado.
- El **RUC del archivo debe ser el del negocio** y su periodo no puede ser futuro.

## Arquitectura

- **Módulo `taxmonth`:**
  - `domain/SireFile`: lectura del archivo, pura y con pruebas.
  - `domain/SunatComparison`: la comparación, pura y con pruebas.
  - Consultas de compras y comprobantes del periodo, y el caso de uso en `TaxMonthUseCases`.
- **Ruta:** `POST /businesses/{id}/tax-month/sunat-check`, con `{fileName, contentBase64}` (hasta 5 MB). Permiso: el dueño o quien configura el negocio, con el extra activo.
- **Frontend:** sección "Comparar con SUNAT" en Tu mes con SUNAT. Sin el extra, explica qué es y que se pide a la plataforma.

## Entregas

| # | Entrega |
|---|---|
| 1 | Extra `SUNAT_CHECK`, lector y comparación (dominio), con pruebas |
| 2 | Ruta, consultas y permisos, con pruebas de integración |
| 3 | Pantalla y recorrido en el navegador |
| 4 | Cierre: `quality.cmd`, revisión de código y de seguridad, `v0.21.0` |

## Resultado (2026-11-22)

Las 4 entregas están hechas. El recorrido `e2e/tax-month-journey.mjs` subió a 12 de 12 pasos y ahora sube un archivo del SIRE.

**Revisión de seguridad:**
- El archivo se lee en memoria y se descarta.
- El RUC del archivo debe ser el del negocio.
- Solo lo usan el dueño o quien configura el negocio, y con el extra activo (probado: un cajero recibe 403 y, sin el extra, `EXTRA_REQUIRED`).
- El zip se lee con tope: un archivo pequeño no puede desplegarse en algo enorme.
- **Arreglo encontrado al revisar:** no había un límite al tamaño de las peticiones. Ahora `RequestSizeFilter` rechaza todo cuerpo de más de 8 MB con 413, también en la subida del certificado.

**Pendiente:** confirmar las posiciones de los campos con el primer archivo real de un cliente piloto.
