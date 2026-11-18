# DARREV GROUP
# ANEXO TECNOLÓGICO 2027
## Catálogo de herramientas, tecnologías, plataformas y estándares

**Fecha de referencia:** 15 de noviembre de 2026  
**Horizonte:** 2027 en adelante  
**Objetivo:** Establecer las herramientas recomendadas para analizar, diseñar, desarrollar, probar, desplegar, proteger, monitorear y mantener el ecosistema SaaS de DARREV.

## 1. REGLAS DE SELECCIÓN TECNOLÓGICA

Todas las herramientas deben evaluarse por:

1. Madurez.
2. Estabilidad.
3. Seguridad.
4. Rendimiento.
5. Compatibilidad.
6. Mantenibilidad.
7. Documentación.
8. Comunidad.
9. Costos.
10. Facilidad de contratación de profesionales.
11. Integración con otras herramientas.
12. Escalabilidad.
13. Portabilidad.
14. Soporte y ciclo de vida.

Clasificación:

- CORE: herramientas fundamentales.
- RECOMMENDED: recomendadas para incorporar.
- OPTIONAL: utilizar solamente si existe una necesidad.
- FUTURE: herramientas para etapas posteriores.

No contratar ni instalar todas las herramientas al comienzo.

Antes de implementar, verificar versiones estables, soporte, licencias, vulnerabilidades y compatibilidad.

No utilizar versiones Alpha, Beta, Canary, Nightly, Snapshot o Release Candidate en producción sin una justificación y autorización expresa.

## 2. GESTIÓN DEL PROYECTO Y DOCUMENTACIÓN

### Herramientas

- GitHub: repositorios, código, pull requests y colaboración.
- GitHub Projects: planificación y seguimiento.
- GitHub Issues: tareas, bugs e incidencias técnicas.
- Notion: documentación empresarial y organización del conocimiento.
- Obsidian: documentación técnica local y conocimiento enlazado, opcional.
- Markdown: documentación versionada junto al código.
- Mermaid: diagramas.
- PlantUML: diagramas técnicos.
- Structurizr: arquitectura C4.
- OpenAPI: contratos de API.
- ADR: Architecture Decision Records.
- MkDocs o Docusaurus: documentación técnica publicada.

### Objetivo

Mantener trazabilidad de:
- Requisitos.
- Decisiones.
- Cambios.
- Arquitectura.
- Procesos.
- Funcionalidades.
- Versiones.
- Incidencias.
- Documentación.

No utilizar herramientas diferentes para el mismo propósito sin una razón clara.

## 3. ANÁLISIS DE NEGOCIO Y PRODUCTO

Herramientas:

- Notion.
- GitHub Projects.
- Miro.
- FigJam.
- diagrams.net.
- Mermaid.
- PlantUML.

Entregables:
- Business Model Canvas.
- Product Strategy.
- Product Requirements Document.
- Software Requirements Specification.
- User Stories.
- Acceptance Criteria.
- Business Process Models.
- Domain Model.
- Roadmap.
- Prioritization Matrix.
- Risk Register.

La documentación debe ser comprensible para el propietario del proyecto y suficientemente precisa para los desarrolladores.

## 4. DISEÑO UX/UI Y DESIGN SYSTEM

### Herramientas

CORE:
- Figma.
- FigJam.
- Storybook.
- Tailwind CSS.
- Radix UI.
- Lucide.

RECOMMENDED:
- shadcn/ui.
- Chromatic, si se necesita revisión visual de componentes.
- Playwright para pruebas visuales.
- Penpot como alternativa de diseño.

### Objetivo

Construir:
- Design System.
- Component Library.
- Design Tokens.
- Wireframes.
- Prototipos.
- Interfaces responsive.
- Flujos de usuario.
- Estados de interacción.
- Documentación de componentes.

La interfaz debe ser profesional, intuitiva, atractiva, accesible, interactiva y adaptable a cada sector.

No generar interfaces repetitivas basadas exclusivamente en tarjetas y dashboards genéricos.

## 5. DESARROLLO FRONTEND

### Stack principal

- Next.js 16.
- React 19.3.
- TypeScript.
- Node.js 26 LTS.
- pnpm.
- Tailwind CSS 4.3.
- Radix UI.
- shadcn/ui.
- Lucide.
- React Hook Form.
- Zod.
- TanStack Query.
- TanStack Table.
- Zustand, cuando sea necesario.

### Herramientas complementarias

- ESLint.
- Prettier.
- Vitest.
- Testing Library.
- Playwright.
- Storybook.
- MSW para simular APIs durante pruebas.

### Reglas

- TypeScript estricto.
- Componentes reutilizables.
- Separación de responsabilidades.
- Gestión clara de estados.
- Accesibilidad.
- Responsive.
- Validaciones.
- Manejo de errores.
- Seguridad.
- Pruebas automatizadas.

No incorporar bibliotecas innecesarias.

## 6. DESARROLLO BACKEND

### Stack principal

- Java 25 LTS.
- Spring Boot 4.1.x estable.
- Spring Security.
- Spring Data JPA.
- Hibernate.
- Spring Validation.
- Spring Modulith, si resulta apropiado para modularidad.
- Maven o Gradle, seleccionar uno.
- OpenAPI.
- Jackson.
- Flyway.

### Herramientas complementarias

- IntelliJ IDEA.
- Visual Studio Code.
- JDK.
- SDKMAN o herramienta equivalente para administrar versiones Java.
- Bruno o Postman para pruebas de API.
- HTTPie como alternativa de línea de comandos.

### Reglas

- Modular Monolith.
- Domain-Driven Design pragmático.
- Clean Architecture / Hexagonal Architecture.
- API-First.
- REST.
- OpenAPI.
- Validaciones.
- Manejo centralizado de errores.
- Autorización por permisos.
- Auditoría.
- Transacciones.
- Idempotencia cuando corresponda.
- Observabilidad.

No convertir cada módulo en un microservicio sin una necesidad real.

## 7. BASES DE DATOS Y ALMACENAMIENTO

### Base de datos principal

- PostgreSQL 18.x estable.
- pgAdmin o DBeaver.
- Flyway.
- PgBouncer cuando se necesite pooling.
- pg_stat_statements para análisis de consultas.

### Caché

- Redis, cuando exista una necesidad real.
- Alternativas compatibles con Redis según licencias y condiciones vigentes.

### Almacenamiento de objetos

- Cloudflare R2.
- S3-compatible APIs.
- Herramientas de sincronización y respaldo compatibles.

### Administración y análisis

- DBeaver.
- pgAdmin.
- EXPLAIN / EXPLAIN ANALYZE.
- Herramientas de monitoreo PostgreSQL.

### Reglas

- Esquemas y relaciones bien definidos.
- Índices.
- Constraints.
- Transacciones.
- Migraciones controladas.
- Backups.
- Restauraciones probadas.
- Separación de datos por cliente.
- Control de conexiones.
- Retención.
- Cifrado.
- Protección de datos sensibles.

No almacenar archivos binarios grandes directamente en PostgreSQL cuando sea más apropiado utilizar almacenamiento de objetos.

## 8. AUTENTICACIÓN, IDENTIDAD Y AUTORIZACIÓN

Herramientas y estándares:

- Spring Security.
- OAuth 2.0.
- OpenID Connect.
- WebAuthn / Passkeys.
- TOTP MFA.
- JWT cuando esté justificado.
- Argon2id para contraseñas cuando se gestione autenticación propia.
- Keycloak como alternativa de Identity Provider.
- Zitadel como alternativa.
- Auth0 o proveedores equivalentes si el costo y las necesidades lo justifican.

La selección debe considerar la identidad centralizada de DARREV, organizaciones, membresías, roles, permisos, sesiones y aislamiento.

No incorporar un proveedor externo de autenticación sin evaluar dependencia, costo, disponibilidad y portabilidad.

## 9. CONTROL DE VERSIONES Y DESARROLLO COLABORATIVO

CORE:

- Git.
- GitHub.
- GitHub Pull Requests.
- GitHub Issues.
- GitHub Projects.
- Conventional Commits.
- Semantic Versioning.
- CODEOWNERS.
- Branch Protection Rules.

Prácticas:

- Revisión de código.
- Pull requests.
- Protección de rama principal.
- Versionado.
- Historial.
- Etiquetas.
- Releases.
- Documentación de cambios.

Evitar subir secretos, contraseñas, claves o archivos sensibles al repositorio.

## 10. INTEGRACIÓN Y DESPLIEGUE CONTINUO

CORE:

- GitHub Actions.
- Docker.
- Docker Compose.
- GHCR o un registro de contenedores compatible.
- Nginx o Traefik.

RECOMMENDED:

- Renovate o Dependabot.
- Release Please, si se necesita automatización de versiones.
- Trivy.
- SonarQube Community.

Pipeline:

1. Checkout.
2. Instalación de dependencias.
3. Validación.
4. Lint.
5. Análisis estático.
6. Pruebas unitarias.
7. Pruebas de integración.
8. Análisis de seguridad.
9. Construcción.
10. Generación de artefactos.
11. Publicación de imagen.
12. Despliegue controlado.
13. Verificación posterior.
14. Rollback si corresponde.

Separar desarrollo, pruebas y producción.

No desplegar automáticamente cambios sin validaciones y controles adecuados.

## 11. INFRAESTRUCTURA Y DEVOPS

Proveedores previstos:

- Namecheap.
- Cloudflare.
- Contabo.

Herramientas:

- Docker.
- Docker Compose.
- Nginx.
- Traefik.
- SSH.
- Linux.
- UFW o firewall equivalente.
- Fail2ban, cuando corresponda.
- Terraform u OpenTofu para infraestructura como código cuando la infraestructura lo justifique.
- Ansible para automatización de configuración de servidores.

No incorporar Kubernetes al inicio.

No implementar una plataforma de infraestructura compleja cuando un VPS bien administrado sea suficiente.

## 12. SEGURIDAD DE APLICACIONES Y CADENA DE SUMINISTRO

Herramientas:

- OWASP ZAP.
- Trivy.
- Semgrep.
- GitHub CodeQL.
- Dependabot.
- Renovate.
- Gitleaks.
- Syft.
- Grype.
- SOPS.
- Infisical o una solución equivalente para secretos.
- 1Password para gestión segura de credenciales humanas y de equipo.

Estándares:

- OWASP Top 10.
- OWASP ASVS.
- OWASP API Security Top 10.
- CIS Controls.
- NIST CSF.
- ISO 27001.
- SSDLC.

Evaluar:

- Dependencias vulnerables.
- Secretos expuestos.
- Imágenes de contenedores.
- Configuraciones inseguras.
- Autorización.
- Autenticación.
- APIs.
- Gestión de sesiones.
- Aislamiento entre organizaciones.
- Protección de archivos.
- Seguridad de backups.

No confiar exclusivamente en escáneres automáticos.

## 13. PRUEBAS Y CONTROL DE CALIDAD

### Frontend

- Vitest.
- Testing Library.
- Playwright.

### Backend

- JUnit.
- Mockito.
- Testcontainers.
- Spring Boot Test.

### API

- Bruno.
- Postman.
- REST Assured.
- OpenAPI.

### Rendimiento

- k6.
- Apache JMeter, como alternativa.

### Seguridad

- OWASP ZAP.
- Trivy.
- Semgrep.

### Tipos de pruebas

- Unitarias.
- Integración.
- End-to-end.
- Contrato.
- Regresión.
- Accesibilidad.
- Seguridad.
- Rendimiento.
- Carga.
- Estrés.
- Recuperación.
- Compatibilidad.

El sistema debe probarse con escenarios reales de negocios y no solamente con datos de demostración.

## 14. OBSERVABILIDAD Y OPERACIONES

CORE:

- OpenTelemetry.
- Sentry.
- Prometheus.
- Grafana.
- Loki.

RECOMMENDED:

- Tempo para trazas.
- Alertmanager.
- Grafana Alloy o colectores compatibles.
- Better Stack como alternativa de monitoreo administrado.

Objetivos:

- Logs estructurados.
- Métricas.
- Trazas.
- Correlation IDs.
- Request IDs.
- Alertas.
- Paneles.
- Errores.
- Incidencias.
- Disponibilidad.
- Rendimiento.
- Seguimiento de despliegues.

No depender únicamente de los logs del VPS principal.

## 15. ANALÍTICA DE PRODUCTO Y NEGOCIO

Herramientas:

- PostHog.
- Metabase.
- Apache Superset.
- Grafana.

Usos:

- Activación de clientes.
- Adopción de módulos.
- Uso de funcionalidades.
- Embudos de contratación.
- Retención.
- Abandono.
- Rendimiento de procesos.
- Indicadores empresariales.
- Reportes operativos.

Diferenciar analítica de producto, analítica operativa y analítica empresarial.

Proteger datos personales y evitar recopilar información innecesaria.

## 16. COMUNICACIONES Y NOTIFICACIONES

Herramientas posibles:

- Resend.
- Amazon SES.
- Postmark.
- SMTP de proveedor confiable.
- Integraciones oficiales de WhatsApp Business cuando se necesiten.
- Servicios SMS compatibles con Perú.

Aplicaciones:

- Confirmaciones.
- Recuperación de acceso.
- Alertas.
- Avisos de vencimiento.
- Renovaciones.
- Incidencias.
- Comunicaciones comerciales autorizadas.

La selección debe considerar entregabilidad, costo, privacidad y compatibilidad con el mercado peruano.

## 17. PAGOS Y FACTURACIÓN EN PERÚ

Proveedores a evaluar:

- Culqi.
- Niubiz.
- Mercado Pago.
- Integraciones bancarias disponibles.
- Proveedores de facturación electrónica compatibles con SUNAT.

No asumir que Stripe está disponible para todas las operaciones comerciales locales ni que un proveedor internacional sustituye automáticamente las necesidades peruanas.

Separar:
- Suscripción SaaS.
- Pago de suscripción.
- Operación comercial del cliente.
- Comprobante tributario.
- Conciliación.
- Reembolso.

No almacenar datos completos de tarjetas.

## 18. AUTOMATIZACIÓN Y PROCESAMIENTO ASÍNCRONO

Herramientas posibles:

- Spring Scheduler.
- Quartz.
- RabbitMQ.
- Redis con colas cuando sea adecuado.
- Temporal para workflows duraderos y complejos, en una etapa posterior.
- n8n para automatizaciones e integraciones externas cuando sea conveniente.

Usos:

- Alertas.
- Importaciones.
- Exportaciones.
- Reportes.
- Notificaciones.
- Procesos programados.
- Reintentos.
- Integraciones.

No incorporar todos los motores de colas simultáneamente.

## 19. INTELIGENCIA ARTIFICIAL Y HERRAMIENTAS DE DESARROLLO

Herramientas para el equipo:

- Claude Code.
- Visual Studio Code.
- IntelliJ IDEA.
- GitHub Copilot, opcional.
- OpenAI Codex, opcional.
- MCP Servers, cuando aporten una integración segura y útil.

Posibles aplicaciones futuras en DARREV:

- Asistente de configuración empresarial.
- Recomendación de módulos.
- Análisis de operaciones.
- Consultas sobre información autorizada.
- Automatización asistida.
- Clasificación de incidencias.
- Ayuda contextual.

Reglas:
- No permitir que un agente modifique producción sin autorización.
- No entregar secretos a agentes.
- Limitar permisos de MCP.
- Revisar cambios de código.
- Validar resultados.
- No confiar en respuestas generadas por IA para operaciones financieras o legales sin controles.

La IA no debe ser una dependencia obligatoria para operar las funciones esenciales de DARREV.

## 20. DOCUMENTACIÓN Y SOPORTE

Herramientas:

- Docusaurus o MkDocs.
- GitHub Issues.
- GitHub Projects.
- OpenAPI.
- Notion.
- Sentry.
- Grafana.

Documentación:
- Manual del propietario.
- Manual de trabajadores.
- Manual de administración.
- Guías por sector.
- Tutoriales.
- Preguntas frecuentes.
- Documentación de APIs.
- Manual de soporte.
- Procedimientos de incidentes.
- Runbooks.
- Procedimientos de recuperación.

## 21. DISEÑO Y PRODUCCIÓN DE CONTENIDO

Para documentación, marketing y materiales:

- Figma.
- Canva.
- Affinity, cuando se necesite diseño gráfico especializado.
- OBS Studio para grabaciones y tutoriales.
- DaVinci Resolve para edición de video.
- Excalidraw para diagramas rápidos.

No son dependencias de la arquitectura SaaS, pero pueden apoyar la comercialización y capacitación.

## 22. HERRAMIENTAS QUE NO SE DEBEN INCORPORAR AUTOMÁTICAMENTE

No incorporar desde el inicio:

- Kubernetes.
- Kafka.
- Service Mesh.
- Microservicios generalizados.
- Data Lake.
- Data Warehouse empresarial.
- Elasticsearch/OpenSearch sin necesidad.
- MongoDB como segunda base de datos sin justificación.
- Múltiples proveedores de caché.
- Múltiples proveedores de mensajería.
- Plataformas enterprise de observabilidad.
- Orquestación compleja de agentes IA.
- Infraestructura física por cada cliente.

Cada incorporación debe resolver un problema demostrado.

## 23. POLÍTICA DE ACTUALIZACIÓN TECNOLÓGICA

El catálogo de herramientas no debe quedar congelado.

Claude debe:

1. Verificar versiones oficiales antes de iniciar una implementación.
2. Consultar documentación oficial.
3. Revisar el ciclo de soporte.
4. Revisar vulnerabilidades conocidas.
5. Verificar compatibilidad.
6. Identificar cambios incompatibles.
7. Evaluar costos.
8. Registrar decisiones.
9. Mantener un inventario de dependencias.
10. Planificar actualizaciones.

Las actualizaciones deben ser controladas y probadas.

No actualizar producción automáticamente solo porque existe una nueva versión.

## 24. PRINCIPIO FINAL

DARREV debe utilizar herramientas modernas y profesionales, pero no perseguir novedades por moda.

La prioridad es construir un sistema seguro, mantenible, escalable, accesible y económicamente sostenible.

La mejor tecnología es la que resuelve correctamente el problema de negocio, se integra con el resto de la arquitectura y puede mantenerse a largo plazo.

**La tecnología debe servir al modelo de negocio de DARREV y no obligar a DARREV a adaptarse a una moda tecnológica.**
