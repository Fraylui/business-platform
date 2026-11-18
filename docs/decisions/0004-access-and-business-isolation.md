# 0004. Acceso y separación entre negocios

**Estado:** aceptada · 2026-11-18

## Contexto

Cada negocio debe quedar aislado de los demás, y una persona puede trabajar en varios negocios con una sola cuenta.

## Decisión

| Tema | Elección |
|---|---|
| **Separación** | Una base de datos y una credencial propias por negocio; una base central solo para identidad y registro |
| **Credenciales de cada base** | Cifradas con AES-256-GCM y atadas a su negocio |
| **Inicio de sesión** | Celular y contraseña, con Argon2id (m=19456, t=2, p=1) |
| **Sesiones** | En el servidor, con token aleatorio guardado como hash y cookie `__Host-`, HttpOnly, Secure y SameSite=Strict |
| **CSRF** | Token de Spring Security para aplicaciones de una sola página |
| **Bloqueo** | 5 intentos fallidos bloquean la cuenta por 15 minutos |
| **Permisos** | Rol, alcance y límite, evaluados en el servidor en cada petición |
| **Registro público** | Tope configurable por hora, porque cada registro crea una base de datos |

## Consecuencias

- Un error en una consulta no puede alcanzar los datos de otro negocio.
- Nadie puede otorgar más poder del que tiene.
- Revocar a un trabajador surte efecto en la siguiente petición.

## Riesgos aceptados por ahora

- **Contraseña de 12 caracteres sin doble verificación.** OWASP recomienda 15 cuando no hay doble verificación; se eligió 12 por facilidad de uso y se puede configurar.
- **Recuperación por correo sin envío real** hasta tener dominio y clave de Resend.
- **Sin doble verificación** todavía. Debe existir antes del primer cliente real.
- **Sin límite de peticiones por dirección IP.** Debe agregarse antes de publicar.
- **El filtro "contratado"** se agrega con las suscripciones, en el Loop 13.
