# Loop 17: Tu mes con SUNAT

## Objetivo

Que el dueño sepa cada mes, en una sola pantalla y en palabras simples:
- cuánto vendió y compró;
- cuánto IGV y cuánto impuesto a la renta le tocaría pagar, de forma aproximada;
- **cuándo vence su declaración**;
- qué podría causarle problemas con SUNAT: pagos en efectivo de S/ 2 000 o más, o pasarse del tope del Nuevo RUS.

Todo eso para tenerlo claro y llevárselo al contador.

**Es control interno, para todos los negocios con RUC.** No envía nada a SUNAT. Decidido el 2026-11-22 (Loop 16b, "Tu mes con SUNAT" como siguiente). Estudio de base: `docs/notes/sunat-obligations-research.md`. Versión al cerrar: `v0.19.0`.

## Reglas (datos, no código)

| Regla | Valor | Fuente |
|---|---|---|
| Cronograma 2026 por último dígito del RUC | Tabla completa de enero a diciembre 2026; diciembre vence en enero 2027 | [SUNAT, cronograma 2026](https://www.sunat.gob.pe/orientacion/cronogramas/2026/cObligacionMensual2026.html) |
| Cronograma 2027 | SUNAT lo publica a inicios de 2027. Hasta entonces se muestra "SUNAT aún no publica la fecha" | Precedente de 2026 |
| IGV del mes | IGV de las ventas menos el IGV de las facturas de compra. Si sale negativo es saldo a favor | [SUNAT Emprender](https://emprender.sunat.gob.pe/principales-impuestos/imp-general-las-ventas-igv) |
| Renta mensual | MYPE Tributario: 1 % hasta 300 UIT al año. RER: 1.5 %. General: según su coeficiente (se muestra 1.5 % como referencia, con aviso de confirmarlo con el contador) | [modelo.pe](https://modelo.pe/blog/regimen-mype-tributario-rmt-2026-tasas-limites/), [tramitesperu](https://tramitesperu.com/sunat/regimen-rer/) |
| Nuevo RUS | Categoría 1 hasta S/ 5 000 al mes (cuota S/ 20); categoría 2 hasta S/ 8 000 (S/ 50); tope de S/ 96 000 al año, contando ingresos y compras | [SUNAT](https://emprender.sunat.gob.pe/ruc/regimenes-tributarios-mype/nuevo-regimen-unico-simplificado-nuevo-rus), [cpesunat](https://cpesunat.com/nuevo-rus/) |
| Bancarización | Pagos desde S/ 2 000 deben ir por banco | [Ley 28194](https://www.sunat.gob.pe/legislacion/itf/l28194.htm) |
| UIT 2026 | S/ 5 500 | [El Peruano](https://elperuano.pe/noticia/285208-mef-establece-en-s-5-500-la-unidad-impositiva-tributaria-para-2026) |

Las tasas y los topes se guardan como datos. El cronograma es un archivo por año (`tax-calendar/2026.json`), que se agrega sin cambiar el código.

## Qué ve el dueño

**Pantalla "Tu mes con SUNAT"** (sección Análisis). Elige el mes, y por defecto ve el anterior, que es el que se declara:

1. **La fecha:** "Tu declaración de octubre vence el miércoles 18 de noviembre", según su RUC. Si faltan 3 días o menos, se resalta.
2. **Ventas del mes:** el total, el valor sin IGV y el IGV, sacados de las ventas reales con el tratamiento de cada producto (gravado, exonerado o inafecto) y la tasa del negocio.
3. **Compras del mes:** el total y el IGV de las facturas de proveedores.
4. **Lo que te tocaría pagar (estimado):**
   - IGV: lo de las ventas menos lo de las compras.
   - Renta: según el régimen.
   - Nuevo RUS: su categoría y su cuota.
5. **Avisos:**
   - Compras de S/ 2 000 o más pagadas en efectivo: "Este gasto no lo reconoce SUNAT si no pagaste por banco".
   - Nuevo RUS cerca del tope: aviso al llegar al 80 % del mes o del año, y si ya se pasó.
6. **"Descargar para tu contador":** las ventas y compras del mes en un archivo para Excel.

Siempre con la frase: "Es un estimado para conversar con tu contador. No reemplaza tu declaración."

**Para un negocio sin RUC** la pantalla no aparece: ese negocio no declara.

## Arquitectura

- **Módulo nuevo `taxmonth`**, un modelo de lectura sobre ventas, compras y el perfil tributario, igual que `report`. Partes:
  - `domain/`: reglas puras con sus pruebas (IGV neto, renta por régimen, categoría y topes del Nuevo RUS, bancarización y cronograma).
  - `application/`: el caso de uso del resumen del mes, con permiso de reportes o de configurar el negocio.
  - `adapter/out/`: consultas SQL agregadas del mes y lectura del cronograma desde JSON.
  - `adapter/in/`: `GET /tax-month?month=2026-10` y la exportación.
- **Aviso mensual:** el sistema de avisos existente recuerda la fecha 3 días antes, para los negocios con RUC.

## Entregas

| # | Entrega |
|---|---|
| 1 | Dominio y cronograma 2026, con pruebas |
| 2 | Resumen del mes en el servidor (consultas, permisos y pruebas de integración) |
| 3 | Pantalla, exportación para el contador y aviso de vencimiento |
| 4 | Cierre: recorrido en navegador, `quality.cmd`, revisión de código y de seguridad, `v0.19.0` |

## Fuera de este loop

- **Archivo para el SIRE** (extra pagado): requiere estudiar sus formatos oficiales.
- **Validar en SUNAT las facturas de proveedores** (extra pagado).
- Percepciones y retenciones.
- Planilla.

## Resultado (2026-11-22)

Las 4 entregas están hechas. Recorrido `e2e/tax-month-journey.mjs`: 9 de 9 pasos, en computadora y celular.

**Decisiones tomadas al construir:**
- **Qué mes se abre:** el próximo a declarar. Es el mes anterior hasta que vence su fecha; después, el mes en curso.
- **Fecha ya vencida:** se muestra en tono neutro, porque el dueño quizá ya declaró.
- **"Para tu contador":** reutiliza la descarga completa del negocio, que ya trae ventas y compras. El archivo del SIRE queda como extra pagado.
- **Tasa del IGV:** vive en `einvoice.IgvRates`, compartida con la facturación, para que la ley esté en un solo lugar.
- **Índices:** se agregaron índices por día en ventas, devoluciones y compras (V35), porque el resumen recorre todas las sucursales.

**Revisión de seguridad:**
- La ruta entra por `BusinessAccess.enter`. Alguien de otro negocio recibe 404, y quien no es dueño ni configura recibe 403 (ambos probados).
- No se aceptan meses futuros.
- Solo lee; no envía nada a SUNAT ni guarda secretos.
- El aviso de vencimiento solo dice el mes y la fecha: ningún monto sale en la notificación.

**Límites conocidos:**
- El tope de 300 UIT del MYPE se compara con las ventas del año con IGV. Es más prudente: sube a 1.5 % un poco antes.
- La renta del Régimen General se muestra al 1.5 % con aviso de confirmarla con el contador.
- El aviso diario asume un solo servidor. Con varios servidores habría que ponerle un candado.
- El cronograma 2027 se agrega como `tax-calendar/2027.json` cuando SUNAT lo publique.
