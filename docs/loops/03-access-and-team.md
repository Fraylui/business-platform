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

## Criterios de las pantallas

| Criterio | Cómo se comprueba |
|---|---|
| Registro en 3 pasos | Recorrido en navegador |
| Inicio y cierre de sesión | Recorrido en navegador |
| Agregar y retirar trabajadores | Recorrido en navegador |
| Crear, editar y eliminar roles | Recorrido en navegador |
| Clave temporal obligatoria de cambiar | Recorrido en navegador |
| Celular, computadora y tema oscuro | Revisión de pantallas |

## Pendiente para cerrar el loop

1. Doble verificación para dueños.
2. Límite de peticiones por dirección IP.
3. Probar el servidor con PostgreSQL en Docker Compose.
4. Confirmar con la lista oficial del INEI los códigos de distrito de Jesús Nazareno y Andrés Avelino Cáceres.
5. Comprar un dominio y configurar el envío real de correos con Resend.
6. Definir cómo soporte verifica a un dueño sin correo; se construye con el panel interno.

## Recuperación de acceso

| Persona | Cómo recupera su acceso |
|---|---|
| Con correo confirmado | Enlace por correo que vence en 30 minutos y sirve una sola vez |
| Trabajador sin correo | El dueño genera una clave temporal desde Equipo |
| Dueño sin correo | Soporte verifica su identidad |

Un negocio no puede cambiar la clave de una persona que también trabaja en otro negocio.
