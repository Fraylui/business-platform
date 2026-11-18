# Loop 3: acceso, negocios y permisos

## Objetivo

Que cada negocio tenga su espacio privado y que cada persona solo pueda hacer lo que le corresponde.

## Criterios del servidor

| Criterio | Cómo se comprueba |
|---|---|
| Registro crea negocio, base propia, sucursal, 8 roles y dueño | Prueba automática |
| Un negocio no puede ver otro | Respuesta 404 y credencial sin acceso a otras bases |
| Inicio y cierre de sesión seguros | Pruebas de cookie, CSRF, bloqueo y cierre en el servidor |
| Contraseñas y tokens ilegibles en la base | Prueba automática |
| Permisos por rol, alcance y límite | Pruebas automáticas |
| Nadie gana poder de más | Pruebas de escalamiento de privilegios |
| Siempre queda un dueño | Prueba automática |
| Trabajador retirado pierde acceso al instante | Prueba automática |

## Pendiente para cerrar el loop

1. Pantallas de registro, inicio de sesión, equipo y roles.
2. Conectar la aplicación de negocios con el servidor.
3. Recuperación de contraseña y doble verificación para dueños.
4. Límite de peticiones por dirección IP.
5. Probar el servidor con PostgreSQL en Docker Compose.
