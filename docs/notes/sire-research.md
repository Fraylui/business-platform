# SIRE: investigación (2026-11-22)

## Qué es

El SIRE (Sistema Integrado de Registros Electrónicos) reemplaza al registro de ventas (**RVIE**) y al registro de compras (**RCE**) que se llevaban como libros electrónicos.

**SUNAT arma una propuesta de cada registro** con los comprobantes electrónicos que conoce. El contribuyente:
- la **acepta**;
- la **reemplaza** con un archivo propio;
- o la **ajusta**, agregando o excluyendo operaciones.

## Quién está obligado

- **Están obligados** los que deben llevar el registro de ventas y el de compras: Régimen General, MYPE Tributario y RER. **El Nuevo RUS no lleva estos registros.**
- Desde junio de 2026 casi todos los obligados ya están en el SIRE. Los PRICOS con más de 2 300 UIT entraron en octubre de 2026 (RS 000125-2026/SUNAT).
- No hay multa por enero a julio de 2026 si se cumplen las condiciones de la norma.

Fuentes: [portal SIRE](https://sire.sunat.gob.pe/), [SUNAT Emprender](https://emprender.sunat.gob.pe/comprobantes-libros/registros-libros-electronicos/sistema-integrado-registros-electronicos-sire), [RS 000125-2026](https://actualidadempresarial.pe/normas-legales/resolucion-de-superintendencia-000125-2026-sunat/ac14b9b1-d01d-4609-926a-5582b3d57d3b), [Perú En Regla](https://peruenregla.com/sire-sunat-octubre-2026-pricos-rvie-rce/), [SYM Contadores](https://symcontadores.com/sire-sunat/).

## La API del SIRE (manual oficial "SIRE Ventas v25")

Fuente: [manual de servicios Web API SIRE Ventas v25](https://cpe.sunat.gob.pe/sites/default/files/inline-files/Manual%20de%20servicios%20Web%20Api%20-%20SIRE_Ventas%20v25.pdf).

**Token:**
- `POST https://api-seguridad.sunat.gob.pe/v1/clientessol/{client_id}/oauth2/token/`, con `grant_type=password` y `scope=https://api-sire.sunat.gob.pe`.
- Se envían `client_id` y `client_secret`, más `username` = RUC + usuario SOL y `password` = clave SOL.
- **El `client_id` y el `client_secret` los genera cada contribuyente** en SUNAT Operaciones en Línea, en "Credenciales de API SUNAT", registrando una aplicación con alcance "MIGE RCE y RVIE - SIRE".

**Servicios** (`https://api-sire.sunat.gob.pe/v1/contribuyente/migeigv/libros/...`):

| Para qué | Ruta |
|---|---|
| Periodos habilitados | `rvierce/padron/web/omisos/140000/periodos` |
| Descargar la propuesta (devuelve un ticket) | `rvie/propuesta/web/propuesta/{periodo}/exportapropuesta?codTipoArchivo=0` (0 txt, 1 Excel, 2 csv) |
| Estado del ticket | `rvierce/gestionprocesosmasivos/web/masivo/consultaestadotickets?perIni&perFin&page&perPage&numTicket` |
| Descargar el archivo (zip) | `rvierce/gestionprocesosmasivos/web/masivo/archivoreporte?nomArchivoReporte&codTipoArchivoReporte&codLibro=140000` |

El libro 140000 es el RVIE; el RCE tiene su propio manual. Para subir archivos de reemplazo se usa el protocolo TUS, con la librería `tus-java-client` 0.5.0.

**Limitaciones importantes:**
1. **No hay ambiente de pruebas.** Todo es producción, así que solo se puede probar con un RUC real, su clave SOL y sus credenciales de API.
2. **Cada negocio debe crear sus credenciales de API en SOL** y entregarnos, además, su usuario y clave SOL. Es un paso técnico que una MYPE difícilmente hace sola.

## Qué aporta a un negocio (conclusión)

Fabricar el archivo del registro aporta poco, porque SUNAT ya arma la propuesta. Lo valioso es **comparar** lo registrado en el sistema con la propuesta de SUNAT:
- **Compras:** facturas a tu RUC que no registraste (gastos olvidados o facturas falsas a tu nombre), y compras que registraste pero SUNAT no tiene (no te dará el crédito del IGV).
- **Ventas:** comprobantes que no llegaron o que SUNAT tiene distintos.
