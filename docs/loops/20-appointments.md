# Loop 20: Citas y agenda

## Objetivo

Que una barbería, un salón, un spa o un taller:
- **agende citas por profesional;**
- **le recuerde al cliente por WhatsApp;**
- marque quién llegó y quién no vino;
- **cobre la cita en un toque**, con sus servicios y su profesional, para que las comisiones salgan solas.

Versión al cerrar: `v0.22.0`.

## Investigación (2026-11-22)

Los sistemas peruanos para barberías y salones coinciden en:
- agenda por profesional;
- recordatorios por WhatsApp;
- adelanto por Yape contra las inasistencias;
- página de reservas en línea;
- caja y comisiones en el mismo sistema.

Fuentes: [Killa](https://www.killa.com.pe/), [HoraFija](https://horafija.com/), [AgendaYa](https://www.agendaya.online/), [WeiBook](https://weibook.co/es-pe/arequipa/barberia), [Salonware](https://salonware.app/), [Citalo](https://www.citalo.app/pe/software-reservas-peluquerias), [Turnito](https://turnito.app/blog/las-mejores-apps-de-reservas-para-manicuras-en-peru-2026/), [ReservaSimple](https://www.reservasimple.com/app-reservas-peluqueria-peru).

Son páginas de los propios proveedores: muestran lo que ofrecen, no lo que más se usa.

Nuestra ventaja es que la agenda, la caja, el stock y las comisiones ya están en el mismo sistema: la cita se cobra sin volver a escribir nada.

## Qué entra en esta versión

1. **Agenda del día por sucursal:**
   - una columna por profesional en computadora, y una lista por profesional en el celular;
   - horario de atención y tamaño del turno configurables.
2. **Nueva cita:**
   - cliente de la lista, o nombre y celular;
   - uno o varios servicios;
   - profesional, o "cualquiera";
   - día y hora, eligiendo entre los turnos libres.
   - La duración es la suma de las duraciones de los servicios. Cada servicio tiene la suya; por defecto, 30 minutos.
3. **Sin cruces:** un profesional no puede tener dos citas a la vez. Se revisa en el servidor, con un candado por profesional.
4. **Recordatorio por WhatsApp:** un enlace `wa.me` con el mensaje listo, sin integraciones pagadas.
5. **Estados:**
   - agendada → llegó → cobrada;
   - o "no vino", o "cancelada", con su motivo.
   - Se muestra cuántas veces faltó el cliente antes.
6. **Cobrar:** crea la venta en la misma operación, con los servicios al precio de hoy y el profesional como "quién atendió".
7. **Reprogramar:** otro día, otra hora u otro profesional.

## Fuera de esta versión (para después)

- **Adelanto por Yape al reservar:** toca la caja y las devoluciones. Va en su propio loop.
- **Página pública de reservas:** expone datos y necesita protección contra abusos. También va aparte.
- Días libres y horarios distintos por profesional.

## Reglas

- **Función del rubro `APPOINTMENTS`:** viene encendida en barbería, salón, spa y taller, y el dueño puede encenderla o apagarla.
- **Permiso:** quien vende en la sucursal agenda, reprograma y cobra, igual que con las órdenes de trabajo.
- **Ajustes de la agenda:** apertura, cierre, días cerrados y tamaño del turno (10, 15, 20, 30 o 60 minutos).
- No se agendan citas en el pasado ni fuera del horario.

## Arquitectura

- **Módulo `sales`, junto a las órdenes de trabajo,** porque cobra con `SaleUseCases.recordAgreed` en la misma transacción.
- **Migración `V36`** con las tablas `appointment_setting`, `service_duration`, `appointment` y `appointment_service`.
- **Rutas:**
  - `GET /branches/{id}/appointments?day=`
  - `POST /branches/{id}/appointments`
  - `PUT /appointments/{id}`
  - `POST /appointments/{id}/status`
  - `POST /appointments/{id}/charge`
  - `GET` y `PUT /appointment-settings`, con las duraciones por servicio.
- **Frontend:** la pantalla `/agenda` en "Operación", y el horario y las duraciones en Ajustes.

## Entregas

| # | Entrega |
|---|---|
| 1 | Migración, reglas de turnos y cruces (dominio) con pruebas |
| 2 | Rutas: agendar, reprogramar, estados, cobrar y ajustes, con pruebas de integración |
| 3 | Pantalla de agenda, nueva cita, recordatorio y cobro |
| 4 | Cierre: recorrido en navegador, `quality.cmd`, revisión de código y de seguridad, `v0.22.0` |

## Resultado (2026-11-22)

Las 4 entregas están hechas. Recorrido `e2e/agenda-journey.mjs`: 9 de 9 pasos, en computadora y celular.

**Decisiones tomadas al construir:**
- **El cobro reutiliza la cotización y `recordAgreed`** de las órdenes de trabajo: los servicios se cobran al precio de hoy, con el profesional en "quién atendió" (comisiones) y en la misma transacción que cierra la cita.
- **Sin cruces:**
  - Un candado de base de datos por profesional y por día (`pg_advisory_xact_lock`) evita que dos personas agenden la misma hora a la vez.
  - Las citas canceladas o de "no vino" liberan la hora.
- **Sin profesional asignado,** la cita nunca choca y aparece en la columna "Sin asignar".
- **El nombre y el celular** de un cliente de la lista los pone el servidor, no el navegador.
- **Las inasistencias anteriores** se cuentan por cliente o, si no está en la lista, por celular.
- **Al agendar para otro día,** la agenda salta a ese día.
- **`DayStepper`** ahora puede mirar días futuros (opción `future`); los reportes siguen mirando solo hacia atrás.
- **La función `APPOINTMENTS`** viene encendida al registrar una barbería, un salón de belleza o un taller. Los negocios ya registrados la encienden en Ajustes.

**Revisión de seguridad:**
- Todas las rutas pasan por `BusinessAccess.enter` y piden vender en la sucursal de la cita. Una cita de otra sucursal responde 404.
- Solo el dueño, o quien configura el negocio, cambia el horario (probado: un cajero recibe 403).
- Agendar y cobrar aceptan la llave de idempotencia, así que un doble toque no duplica la cita ni la venta.
- No hay datos de terceros ni secretos. El recordatorio es un enlace `wa.me`, sin enviar nada desde el servidor.
