# Estudio: completar el RUC solo y detracciones

Hecho el 2026-11-22, antes de construir las mejoras 5 y 6 del Loop 16b.

## Padrón reducido del RUC (SUNAT)

**Lo verificado directamente en el servidor de SUNAT** (cabecera HTTP y los primeros 64 KB del archivo):

| Dato | Valor |
|---|---|
| Dirección | `https://www.sunat.gob.pe/descargaPRR/padron_reducido_ruc.zip` ([página de descarga](https://www.sunat.gob.pe/descargaPRR/mrc137_padron_reducido.html)) |
| Tamaño | 395 MB comprimido; adentro, `padron_reducido_ruc.txt` de **1.58 GB** |
| Actualización | **Diaria**: la página dice "Actualizado al 22/11/2026" y el archivo se modificó hoy a las 04:38 de Lima |
| Formato | Texto separado por `\|`, con encabezado y **codificación ISO-8859-1** (Ó = `0xD3`, Ñ = `0xD1`) |
| Columnas | RUC, nombre o razón social, estado, condición de domicilio, ubigeo y la dirección en partes (tipo de vía, nombre de vía, zona, número, interior, lote, departamento, manzana y kilómetro). Las vacías dicen `-` |
| Estados vistos | ACTIVO, BAJA DE OFICIO, BAJA DEFINITIVA, SUSPENSION TEMPORAL y otros. **En la muestra, solo 52 % estaba activo** |
| Archivo aparte | `padron_reducido_local_anexo.zip` (14 MB) con las direcciones de los locales anexos |

Campos según SUNAT: [orientación](https://orientacion.sunat.gob.pe/padron-reducido-del-ruc-para-descarga). Ninguna de las dos páginas trae condiciones de uso ni licencia.

**Volumen estimado:** unos 23 millones de filas, de las que alrededor de 12 millones están activas.

**Otras formas, descartadas:**
- **Consulta RUC en la web de SUNAT:** es pública y gratis, pero es para personas, no para sistemas ([gob.pe](https://www.gob.pe/institucion/sunat/pages/565-consultar-ruc)).
- **API oficial de SUNAT con credenciales de SOL:** no está confirmado que incluya la búsqueda de RUC; los manuales cubren validar comprobantes.
- **Proveedores externos** (apis.net.pe y otros): dependeríamos de terceros, lo contrario a la decisión del dueño ([[project-einvoice-own]]).
- **DNI:** no hay un padrón gratuito oficial. Queda fuera.

**Datos personales:** los RUC 10 traen nombres de personas, pero el padrón es una fuente pública publicada por SUNAT. Igual se guarda solo lo necesario. Queda para la revisión legal de la Ley 29733.

## Diseño propuesto

- **Una tabla en la base central**, `ruc_registry`, con **solo los RUC activos** (para emitir hace falta el estado activo): RUC, razón social, condición de domicilio, ubigeo y la dirección armada en un solo texto.
- **Carga semanal**, de madrugada (el día y la hora se configuran):
  - Se descarga en flujo, sin guardar el ZIP en disco.
  - Se lee línea a línea y se copia por lotes a una tabla temporal.
  - Al terminar se reemplaza la tabla de golpe: nadie ve una carga a medias, y la memoria usada no crece.
- **Espacio estimado:** de 1.5 a 2 GB en el servidor. La carga tomaría entre 10 y 20 minutos por semana.
- **Uso:**
  - Al escribir un RUC en "Nueva empresa", se completan la razón social y la dirección.
  - Si el RUC no está activo, se avisa: "Ese RUC está dado de baja o no existe".
- **En la laptop de desarrollo** se prueba con un archivo de muestra pequeño, nunca con el padrón entero, porque tiene 8 GB de RAM.

## Detracciones (para el contador)

- **Mantenimiento y reparación de bienes muebles:** 12 %.
- **Otros servicios empresariales:** 12 %.
- **Demás servicios gravados:** 12 %, según [SUNAT Emprender](https://emprender.sunat.gob.pe/principales-impuestos/impuesto-general-las-ventas-igv/sistema-detracciones-igv) y la [RS 071-2018](https://www.sunat.gob.pe/legislacion/superin/2018/071-2018.pdf).
- **Por confirmar:**
  - La tasa del transporte de bienes.
  - Qué agregó la RS 086-2025 al anexo 3.
  - Los códigos exactos de cada servicio.
  - El monto mínimo, que sería más de S/ 700 ([cartilla de SUNAT](https://orientacion.sunat.gob.pe/sites/default/files/inline-files/Cartilla_detracciones.pdf)).
