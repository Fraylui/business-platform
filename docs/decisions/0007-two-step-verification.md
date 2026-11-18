# 0007. Verificación en dos pasos

**Estado:** aceptada · 2026-11-18

## Contexto

Una contraseña robada no debe bastar para entrar a un negocio. Se revisaron NIST SP 800-63B-4 y la guía de OWASP sobre autenticación multifactor.

## Decisión

| Tema | Regla |
|---|---|
| **Método** | Códigos de 6 dígitos de una aplicación de autenticación (TOTP, RFC 6238) |
| **Activación** | Voluntaria por ahora; cada persona la activa desde Mi cuenta |
| **Secreto** | Cifrado con AES-256-GCM, con una clave exclusiva y atado a su dueño |
| **Códigos aceptados** | El actual y el anterior; cada uno sirve una sola vez |
| **Intentos** | 5 fallos bloquean el segundo paso durante 15 minutos |
| **Teléfono perdido** | 10 códigos de recuperación de un solo uso, guardados como hash |
| **Cambios** | Activar pide contraseña; desactivar pide contraseña y código |
| **Avisos** | Cada cambio cierra las otras sesiones y avisa al correo confirmado |

No se usan códigos por SMS: tienen costo por mensaje y son más fáciles de interceptar.

## Configuración

`TWO_STEP_SECRET_KEY` es obligatoria: 32 bytes en Base64, fuera del repositorio. Perder esta clave obliga a todas las personas a activar de nuevo la verificación. `TWO_STEP_ISSUER` es el nombre que muestra la aplicación de autenticación.

## Pendiente

- Definir el proceso de soporte para quien pierde el teléfono y también sus códigos.
- Decidir si será obligatoria para los dueños.
