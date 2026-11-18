# Loop 1: prototipo de la pantalla de venta

## Objetivo

Comprobar con personas reales que vender es fácil, antes de construir el sistema completo.

## Criterios para cerrar este loop

| Criterio | Meta |
|---|---|
| Primera venta sin ayuda | 5 de 5 personas |
| Tiempo de la primera venta | 60 segundos o menos |
| Venta de un producto frecuente | 3 toques |
| Errores que impiden terminar | Ninguno |
| Opinión del dueño | Diría que lo usaría en su negocio |

## Cómo abrir el prototipo

Desde la carpeta principal del proyecto:

```
pnpm install
pnpm dev:platform:local
pnpm verify:web
pnpm --filter @platform/business-app start
```

`pnpm dev:platform:local` debe quedar abierto en su propia ventana. Regístrate con un negocio de prueba para entrar.

- En la computadora: `http://localhost:4173`
- En un celular conectado al mismo Wi-Fi: `http://IP-DE-LA-COMPUTADORA:4173`

Es un prototipo con datos de ejemplo. Lo que se vende queda guardado solo en ese equipo.

## Cómo hacer la prueba (10 minutos por persona)

1. **Di esto y nada más:** "Esto es un sistema de ventas que estamos probando. Se prueba el sistema, no a ti. Di en voz alta lo que piensas."
2. Elige el negocio más parecido al suyo.
3. **No expliques ni señales la pantalla.** Si pregunta algo, responde: "¿Tú qué harías?".
4. Pídele las tareas de su negocio, una por una.
5. Anota dónde duda, qué busca y qué dice.
6. Al terminar, abre **Hoy** y revisa **Resultados de la prueba**.

## Tareas por negocio

### Bodega

1. Un cliente lleva 3 huevos y paga con Yape.
2. Otro lleva 1/4 kg de arroz y un polo talla M, y paga con S/ 50.
3. Rosa Elena Quispe lleva aceite vegetal y queda fiado.

### Botica

1. Un cliente lleva 2 pastillas de paracetamol y paga en efectivo exacto.
2. Otro lleva un blíster de amoxicilina y paga con Plin.
3. Otro lleva un suero oral y una pelota, y paga con S/ 20.

### Repuestos de motos

1. Un cliente lleva 1/2 litro de aceite a granel y paga con Yape.
2. Otro lleva una batería y paga en efectivo exacto.
3. Otro lleva una bujía y un cambio de aceite hecho por Wilber, y paga con S/ 50.

### Barbería

1. Un cliente se hace un corte clásico con Marco y paga con Yape.
2. Otro se hace un corte degradado con Renzo, compra una cera y paga con S/ 50.
3. Otro toma el combo con Yeferson y queda fiado a nombre de Julián Palomino.

## Preguntas al terminar

1. ¿Qué fue lo más fácil?
2. ¿En qué momento te confundiste?
3. ¿Qué le falta para usarlo en tu negocio todos los días?
4. ¿Qué haces hoy para registrar tus ventas?
5. ¿Pagarías S/ 59 al mes si te resuelve esto? ¿Por qué sí o por qué no?

## Registro de resultados

| # | Negocio | Segundos | Toques | Terminó sin ayuda | Dónde dudó | ¿Pagaría S/ 59? |
|---:|---|---:|---:|---|---|---|
| 1 | | | | | | |
| 2 | | | | | | |
| 3 | | | | | | |
| 4 | | | | | | |
| 5 | | | | | | |

No anotes nombres ni teléfonos de las personas que prueban.

## Fuera de este prototipo

Pago dividido entre varios medios, cliente nuevo para fiado, inventario, compras, caja por turnos, usuarios y facturación electrónica. Se construyen en sus propios loops.
