# DARREV GROUP
# DOCUMENTO MAESTRO DEL PROYECTO
## Visión empresarial, modelo de negocio, productos SaaS, funcionalidades, arquitectura y estrategia de desarrollo

**Versión:** 1.0  
**Mercado inicial:** Perú  
**Tipo de empresa:** Empresa tecnológica B2B  
**Modelo:** Software como servicio (SaaS)  
**Estado:** Definición conceptual y estratégica  
**Objetivo:** Establecer el contexto integral del proyecto desde cero para su análisis, planificación y posterior desarrollo con Claude Code.

---

# 1. INSTRUCCIONES GENERALES PARA CLAUDE CODE

Antes de realizar cualquier actividad, debes comprender completamente este documento.

No debes comenzar a programar inmediatamente.

Primero debes:
1. Comprender el modelo de negocio de DARREV.
2. Comprender el mercado al que se dirige.
3. Comprender la estructura de productos SaaS.
4. Comprender la arquitectura empresarial y tecnológica.
5. Identificar las funcionalidades comunes y las especializadas.
6. Comprender el sistema de personalización.
7. Identificar las decisiones confirmadas y las pendientes.
8. Analizar la viabilidad técnica y económica.
9. Detectar contradicciones, dependencias y riesgos.
10. Proponer una organización profesional del proyecto.

**Reglas obligatorias:**

- No inventar decisiones que todavía no se han tomado.
- No modificar los principios fundamentales del negocio.
- No desarrollar todas las funcionalidades desde el principio.
- No introducir microservicios, Kubernetes u otras tecnologías complejas por moda.
- No crear un ERP rígido que obligue a todos los negocios a trabajar igual.
- No construir una aplicación distinta desde cero para cada cliente.
- No asumir que todos los negocios necesitan las mismas funcionalidades.
- No obligar a contratar módulos, equipos o integraciones innecesarias.
- No limitar artificialmente las operaciones comerciales de los clientes.
- No sacrificar seguridad, integridad de datos, rendimiento o mantenibilidad por rapidez.
- No generar código hasta que se solicite expresamente.
- Cuando se solicite código, utilizar nombres técnicos en inglés y explicar las decisiones en español.

La prioridad es construir una plataforma empresarial sólida, modular, escalable, segura, intuitiva y económicamente sostenible.

---

# 2. IDENTIDAD Y VISIÓN DE DARREV

DARREV será una empresa tecnológica dedicada al desarrollo, comercialización, implementación y operación de soluciones de software empresarial mediante el modelo SaaS.

Su mercado inicial será Perú, con posibilidad de expansión a otros países en el futuro.

DARREV no será simplemente una empresa que desarrolla páginas web o sistemas personalizados para cada cliente.

Su propósito será crear un ecosistema de productos SaaS especializados que permita a diferentes negocios administrar, controlar, organizar y mejorar sus operaciones.

## 2.1. Visión

Construir un ecosistema tecnológico empresarial flexible y accesible que permita a los negocios administrar sus actividades mediante herramientas digitales adaptables a sus necesidades.

## 2.2. Misión

Proporcionar soluciones tecnológicas que simplifiquen la gestión empresarial, reduzcan tareas manuales, mejoren el control de las operaciones y permitan que los negocios crezcan sin tener que reemplazar continuamente sus sistemas.

## 2.3. Posicionamiento

DARREV será una empresa de productos SaaS B2B multisectoriales.

No será:
- Una agencia tradicional de desarrollo de software.
- Un ERP universal rígido.
- Un conjunto de aplicaciones desconectadas.
- Una plataforma exclusivamente para tiendas.
- Un sistema que obligue a utilizar todas sus funcionalidades.
- Una solución dirigida únicamente a grandes corporaciones.

Sí será:
- Un ecosistema de productos empresariales.
- Una plataforma modular.
- Un conjunto de capacidades compartidas.
- Una solución configurable por negocio.
- Un sistema que pueda crecer con cada organización.
- Una alternativa para negocios que actualmente trabajan con cuadernos, hojas de cálculo, sistemas aislados o procesos manuales.

---

# 3. PRINCIPIO FUNDAMENTAL DEL PROYECTO

## El software se adapta al negocio, no el negocio al software.

Este principio debe orientar todas las decisiones de producto, diseño, arquitectura y experiencia de usuario.

Cada negocio tiene su propia manera de trabajar.

Dos establecimientos del mismo rubro pueden tener:
- Distintos procesos.
- Diferentes tipos de clientes.
- Diferentes productos y servicios.
- Diferentes condiciones de venta.
- Distintas sucursales.
- Distintas políticas de precios.
- Diferentes formas de cobro.
- Diferentes trabajadores y responsabilidades.
- Distintas necesidades de información.
- Diferentes reglas y alertas.

DARREV debe permitir que cada negocio configure su entorno sin obligarlo a seguir un modelo operativo único.

La plataforma debe proporcionar herramientas y recomendaciones, pero el cliente decide cómo organizar su negocio, dentro de reglas de integridad, seguridad y funcionamiento.

## 3.1. Principios de diseño empresarial

1. Business Autonomy: autonomía del negocio.
2. Deep Customization: personalización funcional y visual.
3. Modular Adoption: contratación modular.
4. Progressive Growth: crecimiento progresivo.
5. Interoperability: convivencia con sistemas externos.
6. User-Centered Experience: experiencia según las responsabilidades del usuario.
7. Data Ownership and Portability: propiedad y portabilidad de datos.
8. Transparency: precios y límites transparentes.
9. Security: seguridad desde el diseño.
10. Simplicity: configuración intuitiva.
11. Reliability: fiabilidad operativa.
12. Accessibility: uso desde diferentes dispositivos.
13. Adaptability: adaptación a cambios empresariales.
14. Continuity: continuidad del servicio.
15. Efficiency: reducción de tareas repetitivas.

La flexibilidad no significa permitir configuraciones incoherentes. El sistema debe proteger las relaciones, reglas, permisos y datos.

---

# 4. MODELO DE NEGOCIO

## 4.1. Modelo principal

DARREV utilizará el modelo Software as a Service (SaaS).

Los clientes no comprarán el código fuente del sistema. Contratarán el derecho de uso de productos y funcionalidades mediante suscripciones.

DARREV mantendrá y administrará:
- Infraestructura.
- Aplicaciones.
- Bases de datos.
- Seguridad.
- Actualizaciones.
- Mantenimiento.
- Disponibilidad.
- Copias de seguridad.
- Soporte.
- Evolución de los productos.

El cliente utilizará el software desde Internet mediante una aplicación web y, posteriormente, otros canales o aplicaciones cuando corresponda.

## 4.2. Fuentes de ingresos

El modelo comercial podrá combinar:

**A. Suscripciones**
- Suscripción base.
- Planes por nivel.
- Suscripciones mensuales.
- Suscripciones anuales.

**B. Módulos adicionales**
El cliente puede contratar capacidades adicionales según su actividad.

**C. Capacidades adicionales**
- Más usuarios.
- Más sucursales.
- Más almacenes.
- Mayor almacenamiento.
- Mayor volumen de operaciones.
- Capacidades de administración ampliadas.

**D. Complementos**
- Integraciones externas.
- Automatizaciones.
- Analítica avanzada.
- Funcionalidades especializadas.
- Inteligencia artificial cuando se implemente.
- Conexiones con dispositivos.

**E. Servicios profesionales**
- Configuración inicial asistida.
- Implementación.
- Migración de información.
- Capacitación.
- Soporte especializado.
- Integraciones particulares.

Cada costo adicional debe ser transparente y aprobado por el cliente.

No cobrar arbitrariamente por cada producto, cliente o registro almacenado. Los límites deben relacionarse con el consumo real, el costo de infraestructura y el valor de las capacidades contratadas.

## 4.3. Configuración comercial

DARREV debe permitir:
- Planes predefinidos.
- Paquetes por sector.
- Paquetes personalizados.
- Contratación de módulos.
- Complementos opcionales.
- Ampliación de capacidades.
- Cambios de plan.
- Contratación de servicios profesionales.

El cliente debe conocer el precio antes de contratar.

No activar complementos de pago sin autorización.

## 4.4. Proceso comercial

1. El interesado visita la página de DARREV.
2. Conoce los productos y sectores disponibles.
3. Crea su cuenta.
4. Registra información de su negocio.
5. Describe sus actividades y necesidades.
6. DARREV analiza el modelo de negocio.
7. DARREV prepara una propuesta de configuración.
8. El cliente revisa la propuesta.
9. Puede quitar, añadir o modificar funcionalidades.
10. Revisa el precio.
11. Acepta las condiciones.
12. Realiza el pago.
13. DARREV activa el entorno contratado.
14. Se ejecuta la configuración inicial.
15. Se capacita y acompaña al cliente cuando corresponda.

## 4.5. Pagos

Para el mercado peruano se pueden contemplar:
- Transferencias bancarias.
- Yape.
- Plin.
- Pasarelas de pago como Culqi, Niubiz o Mercado Pago, después de evaluar su integración.

Los pagos manuales deben verificarse antes de activar una suscripción.

No confiar únicamente en capturas de pantalla.

No almacenar directamente números completos de tarjetas ni códigos CVV.

## 4.6. Gestión de suscripciones

Estados posibles:
- Pending.
- Active.
- Past Due.
- Suspended.
- Cancelled.
- Expired.

Definir posteriormente:
- Períodos de gracia.
- Renovaciones.
- Suspensiones.
- Reactivaciones.
- Cancelaciones.
- Exportación de información.
- Retención de datos.
- Condiciones de terminación.

---

# 5. MERCADO OBJETIVO

## 5.1. Mercado inicial

DARREV comenzará atendiendo:

1. Emprendedores.
2. Personas naturales con negocio.
3. Microempresas.
4. Pequeñas empresas.

Posteriormente podrá ampliar su atención a empresas medianas.

Las grandes empresas y corporaciones no serán el objetivo inicial. Se evaluarán cuando exista suficiente capacidad tecnológica, financiera, operativa y de soporte.

## 5.2. Realidad empresarial peruana

DARREV debe considerar que:
- Algunos negocios están inscritos en el Nuevo RUS.
- Otros pertenecen al Régimen MYPE Tributario.
- Otros están en el Régimen General.
- Algunos tienen RUC y otros pueden estar en etapas iniciales de formalización.
- No todos necesitan facturación electrónica dentro del software.
- Algunos ya utilizan un contador o sistema contable externo.
- Otros tienen una sola persona trabajando.
- Otros tienen varios trabajadores y sucursales.
- Algunos trabajan con inventario.
- Otros venden servicios.
- Otros combinan productos y servicios.
- Algunos cobran inmediatamente.
- Otros venden al crédito o liquidan periódicamente.

La plataforma debe poder adaptarse a diferentes niveles de formalización y complejidad, sin representar incorrectamente las obligaciones legales.

La clasificación empresarial legal peruana por ventas se basa en UIT y debe verificarse con la normativa vigente al implementar los criterios comerciales.

---

# 6. CATÁLOGO DE SECTORES Y NEGOCIOS

El catálogo inicial contempla trece grandes grupos comerciales.

Los nombres de las líneas son nombres de trabajo y pueden cambiar.

## 6.1. Commerce

- Bodegas.
- Abarrotes.
- Minimarkets.
- Supermercados pequeños.
- Bazares.
- Ferreterías.
- Librerías.
- Papelerías.
- Tiendas minoristas.
- Tiendas mayoristas.
- Distribuidoras comerciales.

## 6.2. Automotive

- Talleres mecánicos.
- Talleres de motocicletas.
- Repuestos de automóviles.
- Repuestos de motocicletas.
- Accesorios para vehículos.
- Llantas y neumáticos.
- Lubricantes y aceites.
- Baterías.
- Servicios de mantenimiento.

## 6.3. Technology

- Tiendas de celulares.
- Accesorios para celulares.
- Computadoras.
- Laptops.
- Impresoras.
- Suministros informáticos.
- Electrónica.
- Cámaras.
- Videovigilancia.
- Servicio técnico.
- Reparación de equipos.

## 6.4. Fashion

- Tiendas de ropa.
- Calzado.
- Carteras.
- Mochilas.
- Accesorios.
- Joyas.
- Bisutería.
- Uniformes.
- Confecciones.

## 6.5. Home & Construction

- Tiendas de muebles.
- Colchones.
- Electrodomésticos.
- Artículos para el hogar.
- Utensilios.
- Productos de limpieza.
- Pinturas.
- Herramientas.
- Materiales de construcción.
- Decoración.
- Iluminación.

## 6.6. Lifestyle

- Jugueterías.
- Artículos deportivos.
- Instrumentos musicales.
- Belleza.
- Cosméticos.
- Perfumerías.
- Peluquerías especializadas.
- Productos para mascotas.
- Regalos.
- Novedades.

## 6.7. Services

- Barberías.
- Peluquerías.
- Gimnasios.
- Spas.
- Centros de estética.
- Lavanderías.
- Estudios de tatuajes.
- Servicios profesionales.

## 6.8. Food

- Restaurantes.
- Pollerías.
- Cevicherías.
- Pizzerías.
- Cafeterías.
- Comida rápida.
- Servicios de alimentación.

## 6.9. Reservations

Rubros seleccionados expresamente:

1. Canchas de grass sintético.
2. Canchas de grass natural.
3. Canchas de vóley.
4. Polideportivos privados.

Un establecimiento puede disponer de varias canchas, disciplinas, espacios y recursos reservables.

## 6.10. Stay

- Hoteles.
- Hostales.
- Hospedajes.
- Alojamientos turísticos.

## 6.11. Transport & Logistics

- Empresas de encomiendas.
- Transporte de pasajeros.
- Distribución.
- Reparto.
- Agencias de viajes.
- Servicios logísticos.

## 6.12. Agro

- Empresas agrícolas.
- Productores agropecuarios.
- Comercialización agrícola.
- Distribución de insumos agrícolas.
- Producción.
- Cosecha.

## 6.13. Health

- Consultorios odontológicos.
- Consultorios médicos.
- Clínicas.
- Centros médicos.
- Boticas.
- Farmacias.
- Centros de atención sanitaria.

Los sistemas sanitarios requieren controles sectoriales, privacidad y cumplimiento normativo específico. No asumir que una gestión comercial general equivale a un sistema clínico completo.

## 6.14. Negocios con actividades mixtas

Un negocio puede desarrollar varias actividades.

Ejemplos:
- Una botica puede vender medicamentos, cosméticos, agua, juguetes y accesorios de celulares.
- Una tienda de celulares puede vender equipos y ofrecer reparaciones.
- Una ferretería puede vender productos y prestar servicios de instalación.
- Una distribuidora puede vender al por mayor y menor.
- Un hotel puede tener restaurante y alquiler de espacios.

No limitar al negocio a una sola actividad.

---

# 7. PRODUCTOS SAAS Y NÚCLEO COMPARTIDO

DARREV tendrá productos especializados, pero no debe desarrollar trece sistemas independientes.

Debe existir un núcleo tecnológico compartido.

## 7.1. Capacidades universales

- Identity Management.
- Organization Management.
- Tenant Management.
- User Management.
- Membership Management.
- Roles & Permissions.
- Subscription Management.
- Billing & Payments.
- Configuration Management.
- Notification Management.
- Document Management.
- Audit Management.
- Reporting Foundation.
- Integration Management.

## 7.2. Capacidades comerciales reutilizables

- Customer Management.
- Supplier Management.
- Product Catalog.
- Service Catalog.
- Inventory Management.
- Sales Management.
- Order Management.
- Purchase Management.
- Cash Management.
- Payment Management.
- Accounts Receivable.
- Accounts Payable.
- Employee Management.
- Asset Management.
- Maintenance Management.
- Delivery Management.

## 7.3. Especialización sectorial

Ejemplos:

Boticas:
- Lotes.
- Fechas de vencimiento.
- Presentaciones.
- Unidades.
- Control de productos sujetos a condiciones especiales.

Restaurantes:
- Pedidos.
- Comandas.
- Cocina.
- Recetas.
- Ingredientes.
- Mesas.

Hoteles:
- Habitaciones.
- Reservas.
- Check-in.
- Check-out.
- Limpieza.
- Disponibilidad.

Talleres:
- Vehículos.
- Diagnósticos.
- Cotizaciones.
- Órdenes de reparación.
- Repuestos.
- Garantías.

Canchas:
- Espacios deportivos.
- Disciplinas.
- Horarios.
- Reservas.
- Tarifas.
- Adelantos.
- Cancelaciones.

Distribuidoras:
- Almacenes.
- Precios mayoristas.
- Precios minoristas.
- Clientes frecuentes.
- Pedidos.
- Entregas.
- Crédito comercial.

---

# 8. MODELO DE ORGANIZACIONES Y CUENTAS

No confundir identidad, usuario, organización, razón social, sucursal y suscripción.

## 8.1. Conceptos

- Customer Account: cuenta del cliente contratante.
- Tenant: espacio organizacional y de datos.
- Organization: organización que utiliza el sistema.
- Legal Entity: entidad jurídica o razón social.
- Brand: marca comercial.
- Business Activity: actividad del negocio.
- Branch: sucursal.
- Warehouse: almacén.
- Cash Register: caja.
- User: persona que utiliza la plataforma.
- Membership: relación de una persona con una organización.
- Role: conjunto de responsabilidades.
- Permission: acción autorizada.

## 8.2. Estructura

Una organización puede tener:
- Una o varias razones sociales.
- Una o varias marcas.
- Una o varias sucursales.
- Uno o varios almacenes.
- Una o varias cajas.
- Diferentes actividades comerciales.
- Diferentes trabajadores.
- Diferentes áreas y departamentos.

Un grupo empresarial podrá administrar varias organizaciones, manteniendo separación legal, financiera y operativa.

## 8.3. Identidad centralizada

Cada persona debe tener una sola identidad personal en DARREV.

Puede pertenecer a varias organizaciones y tener distintos permisos en cada una.

Ejemplo:
Una persona puede ser:
- Propietaria de una tienda.
- Administradora de un restaurante.
- Trabajadora de una distribuidora.

No necesita crear tres cuentas personales.

La suscripción pertenece a la organización, no al trabajador.

Cuando un trabajador deja una empresa se revoca su membresía, sin eliminar el historial de operaciones.

## 8.4. Espacios de DARREV

**DARREV Web**
- Sitio institucional.
- Productos.
- Sectores.
- Precios.
- Registro.
- Contratación.

**DARREV App**
- Espacio de trabajo de propietarios.
- Administradores.
- Trabajadores.
- Operaciones empresariales.

**DARREV Internal**
- Portal privado del personal DARREV.
- Soporte.
- Administración.
- Operaciones.
- Supervisión.
- Gestión de clientes y servicios.

Los nombres de dominios y subdominios se definirán en la implementación.

---

# 9. CONFIGURACIÓN GUIADA DEL NEGOCIO

Este es uno de los componentes más importantes del modelo de negocio.

No queremos que el cliente tenga que construir todo desde cero ni contratar obligatoriamente a un técnico para configurar formularios.

DARREV debe actuar como un asesor de configuración empresarial.

## 9.1. Proceso

1. El cliente explica su negocio.
2. DARREV recopila sus necesidades.
3. DARREV analiza su actividad.
4. Identifica operaciones y problemas.
5. Recomienda productos y módulos.
6. Propone formularios y datos.
7. Sugiere roles y permisos.
8. Propone procesos.
9. Sugiere paneles y reportes.
10. Recomienda alertas.
11. Identifica integraciones y equipos.
12. Calcula el precio.
13. Presenta una propuesta.
14. El cliente revisa y modifica.
15. El cliente acepta.
16. DARREV configura el entorno.

## 9.2. Información que puede solicitar

- Actividad principal.
- Actividades adicionales.
- Productos y servicios.
- Número de sucursales.
- Trabajadores.
- Almacenes.
- Cajas.
- Clientes.
- Proveedores.
- Formas de venta.
- Formas de cobro.
- Condiciones de crédito.
- Entregas.
- Herramientas actuales.
- Problemas actuales.
- Equipos disponibles.
- Necesidades de información.
- Presupuesto.

No mostrar cientos de preguntas técnicas. La recopilación debe ser progresiva y contextual.

## 9.3. Propuesta personalizada

DARREV debe preparar una propuesta que indique:
- Productos.
- Módulos.
- Funcionalidades.
- Formularios.
- Campos.
- Relaciones entre datos.
- Roles.
- Permisos.
- Procesos.
- Paneles.
- Reportes.
- Alertas.
- Integraciones.
- Equipos.
- Costos.
- Dependencias.

El cliente puede aceptar, eliminar, agregar o modificar opciones.

## 9.4. Niveles de personalización

**Nivel 1. Básico**
- Plantillas.
- Configuraciones sencillas.
- Opciones predefinidas.
- Formularios ajustables.
- No requiere conocimientos técnicos.

**Nivel 2. Personalizado**
- Campos.
- Formularios.
- Paneles.
- Roles.
- Permisos.
- Procesos.
- Documentos.
- Reglas de negocio.

Debe poder hacerse visualmente, sin programación.

**Nivel 3. Avanzado**
- Integraciones especiales.
- Automatizaciones complejas.
- Reglas particulares.
- Extensiones.
- Requisitos especiales.

Puede requerir asistencia de DARREV o servicios profesionales.

## 9.5. Principio

Simplicidad para el usuario, flexibilidad en el sistema.

No iniciar con un constructor técnico genérico que obligue al cliente a diseñar todo.

Las plantillas sectoriales son puntos de partida, no estructuras rígidas.

---

# 10. PERSONALIZACIÓN Y BUSINESS STUDIO

Se propone un espacio futuro denominado provisionalmente Business Studio.

Su objetivo será permitir que los negocios organicen su entorno.

Componentes conceptuales:

- Organization Builder.
- Workspace Designer.
- Module Manager.
- Workflow Builder.
- Form Builder.
- Role Designer.
- Dashboard Designer.
- Document Designer.
- Automation Builder.

El cliente podrá configurar:
- Formularios.
- Campos.
- Vistas.
- Paneles.
- Procesos.
- Estados.
- Roles.
- Permisos.
- Documentos.
- Alertas.
- Automatizaciones.
- Sucursales.
- Áreas.
- Preferencias.

Esta capacidad se incorporará progresivamente. No es necesario construir todas las herramientas avanzadas en el MVP.

El sistema debe:
- Mostrar dependencias.
- Explicar consecuencias.
- Validar configuraciones.
- Permitir deshacer cambios cuando sea posible.
- Mantener historial de modificaciones.
- Evitar configuraciones que rompan procesos esenciales.
- No ejecutar operaciones económicas sin autorización.

---

# 11. CLIENTES Y RELACIONES COMERCIALES

Los negocios no tienen un solo tipo de cliente.

DARREV debe contemplar:

- Clientes particulares.
- Clientes empresariales.
- Clientes institucionales.
- Clientes mayoristas.
- Clientes minoristas.
- Revendedores.
- Clientes digitales.
- Clientes frecuentes.
- Clientes ocasionales.
- Clientes nuevos.
- Clientes antiguos.

Las categorías no son necesariamente excluyentes.

Una persona o empresa puede ser cliente y proveedor al mismo tiempo.

## 11.1. Información de clientes

Según las necesidades:
- Nombre.
- DNI o RUC.
- Teléfonos.
- Correo.
- Direcciones.
- Representantes.
- Sucursales.
- Historial.
- Precios especiales.
- Descuentos.
- Crédito.
- Pagos.
- Contratos.
- Preferencias.
- Reclamos.

No todos los negocios necesitan un CRM avanzado.

Distinguir ficha básica de cliente y gestión comercial avanzada.

## 11.2. Acuerdos comerciales

DARREV debe contemplar:
- Tarifas especiales.
- Descuentos.
- Precios por volumen.
- Crédito comercial.
- Límites de crédito.
- Cuenta corriente.
- Liquidaciones periódicas.
- Condiciones contractuales.
- Servicios incluidos.
- Historial de pagos.

Ejemplo de encomiendas:

Una tienda de Ayacucho envía mercadería frecuentemente a Lima.

Negocia una tarifa especial por volumen y frecuencia.

Cada envío se registra individualmente. Los importes se acumulan y se realiza una liquidación semanal, quincenal o mensual.

El cliente puede pagar:
- Todo.
- Una parte.
- Después del vencimiento acordado.

Debe diferenciarse:
- Operación.
- Cargo.
- Deuda.
- Liquidación.
- Pago.
- Saldo pendiente.

La liquidación no equivale a un pago ni sustituye los comprobantes tributarios.

---

# 12. OPERACIONES QUE PUEDEN OCURRIR EN UN NEGOCIO

DARREV debe considerar que una operación empresarial puede tener diferentes estados y situaciones.

## 12.1. Clientes

- Registro.
- Actualización.
- Clasificación.
- Negociación.
- Descuentos.
- Crédito.
- Adelantos.
- Deudas.
- Pagos parciales.
- Saldos a favor.
- Contratos.
- Reclamos.
- Devoluciones.

## 12.2. Ventas

- Venta directa.
- Cotización.
- Pedido.
- Venta mayorista.
- Venta minorista.
- Precio negociado.
- Promoción.
- Adelanto.
- Pago parcial.
- Crédito.
- Entrega pendiente.
- Cancelación.
- Anulación.
- Devolución.
- Cambio.
- Venta por diferentes canales.

## 12.3. Dinero

- Ingresos.
- Pagos.
- Adelantos.
- Cuentas por cobrar.
- Cuentas por pagar.
- Gastos.
- Caja chica.
- Reembolsos.
- Préstamos.
- Liquidaciones.
- Cierres de caja.
- Diferencias.
- Conciliaciones.

No todo ingreso de dinero es una venta y no toda venta se cobra inmediatamente.

## 12.4. Productos e inventario

- Productos nuevos.
- Agotados.
- Reservados.
- Separados.
- Dañados.
- Vencidos.
- Perdidos.
- Robados.
- Devueltos.
- En garantía.
- En reparación.
- Prestados.
- En consignación.
- En tránsito.
- Transferidos.
- Con diferencias físicas.

Contemplar presentaciones, variantes, unidades, lotes y series según el sector.

## 12.5. Compras y proveedores

- Proveedores habituales.
- Proveedores ocasionales.
- Contratos.
- Precios negociados.
- Compras al contado.
- Compras al crédito.
- Adelantos.
- Entregas parciales.
- Productos incorrectos.
- Productos dañados.
- Devoluciones.
- Garantías.
- Retrasos.

## 12.6. Trabajadores

- Ingreso.
- Cambio de puesto.
- Cambio de sucursal.
- Cambio de funciones.
- Permisos.
- Vacaciones.
- Ausencias.
- Tardanzas.
- Turnos.
- Horas extra.
- Comisiones.
- Bonos.
- Anticipos.
- Préstamos.
- Entrega de equipos.
- Capacitación.
- Salida.

Las funciones laborales y de planillas deben cumplir la normativa vigente cuando se implementen.

## 12.7. Operaciones y servicios

- Programación.
- Reservas.
- Cancelaciones.
- Reprogramaciones.
- Trabajos pendientes.
- Trabajos en ejecución.
- Trabajos terminados.
- Garantías.
- Tercerización.
- Adelantos.
- Contratos recurrentes.
- Mantenimiento.
- Entregas.
- Recojos.
- Alquileres.

## 12.8. Equipos e instalaciones

- Averías.
- Mantenimiento.
- Préstamos.
- Alquileres.
- Asignaciones.
- Remodelaciones.
- Cierres temporales.
- Falta de energía.
- Falta de Internet.
- Falta de materiales.
- Ocupación de espacios.
- Reemplazos.
- Bajas de activos.

## 12.9. Excepciones

- Error de venta.
- Diferencia de caja.
- Pérdida.
- Morosidad.
- Incumplimiento de proveedor.
- Pedido incompleto.
- Reclamo.
- Robo.
- Caída del sistema.
- Operación duplicada.

Deben existir mecanismos de incidencias, investigación, autorización, corrección y auditoría.

No crear una función aislada para cada situación. Utilizar capacidades comunes, operaciones, estados, eventos y reglas sectoriales.

---

# 13. CATÁLOGO MAESTRO EMPRESARIAL

El sistema debe organizar la información empresarial de forma coherente.

## 13.1. Grandes grupos

1. Entidades.
2. Datos.
3. Operaciones.
4. Recursos.
5. Control.
6. Resultados.

## 13.2. Dominios maestros

- Organization.
- People.
- Locations.
- Commercial Catalog.
- Inventory.
- Assets.
- Resources.
- Suppliers.
- Purchases.
- Sales.
- Finance.
- Sector Operations.
- Logistics.
- Personnel.
- Documents.
- Maintenance.
- Communication.
- Marketing.
- Compliance.
- Control & Security.
- Analytics.
- Integrations.

## 13.3. Diferencias importantes

- Producto comercial: se vende.
- Servicio: se presta.
- Activo fijo: se utiliza a largo plazo.
- Herramienta: se utiliza para trabajar.
- Insumo: se consume durante una actividad.
- Materia prima: se transforma.
- Recurso operativo: capacidad necesaria para operar.

Una computadora puede ser un activo para una empresa y un producto para una tienda.

El modelo debe permitir relaciones y tipos sin duplicar innecesariamente entidades.

---

# 14. VENTAS, PAGOS Y DOCUMENTOS

Separación obligatoria:

1. Venta registrada internamente.
2. Pago registrado.
3. Ticket o documento interno.
4. Comprobante tributario.

Una venta registrada no significa que esté pagada.

Un pago puede ser parcial.

Un ticket interno no se convierte en comprobante tributario por imprimirse.

## 14.1. Documentos internos

- Ticket interno de venta.
- Comanda.
- Orden de trabajo.
- Nota de pedido.
- Orden de despacho.
- Ticket de atención.
- Constancia interna de adelanto.
- Nota de traslado.
- Reporte de cierre.
- Acta de entrega.
- Documentos y archivos internos.

## 14.2. Componentes

- Sales Management.
- Payment Management.
- Receipt & Internal Document Management.
- Electronic Invoicing.
- Document Management.
- Hardware Integration.

## 14.3. Facturación electrónica

La facturación electrónica dentro de DARREV será una capacidad opcional.

El negocio podrá:
- Utilizar un proveedor externo.
- Integrar su sistema actual.
- Contratar una solución de facturación compatible.
- No utilizar la emisión electrónica dentro de DARREV si no la necesita allí.

Esto no elimina sus obligaciones legales.

Los registros internos no deben presentarse como comprobantes oficiales.

Los regímenes tributarios y tipos de comprobantes deben manejarse según las reglas vigentes de SUNAT.

---

# 15. INVENTARIO Y PRODUCTOS

DARREV debe admitir diferentes modelos de inventario.

Ejemplos:
- Productos por unidad.
- Productos por peso.
- Productos por volumen.
- Paquetes.
- Presentaciones.
- Variantes.
- Tallas.
- Colores.
- Series.
- Lotes.
- Fechas de vencimiento.
- Productos con garantía.
- Productos consignados.
- Productos reservados.

Una misma empresa puede tener diferentes almacenes y sucursales.

El producto puede tener un catálogo central y existencias distribuidas por ubicación.

Las transferencias deben mantener estados:
- Solicitada.
- Aprobada.
- En tránsito.
- Recibida.
- Observada.
- Cancelada.

Los movimientos deben ser trazables y auditables.

---

# 16. ALERTAS Y NOTIFICACIONES CONFIGURABLES

Capacidad transversal provisional: Smart Alerts & Notifications.

Este componente debe ser completamente configurable según las necesidades del negocio.

No imponer períodos fijos.

## 16.1. Anticipación

Permitir:
- Minutos.
- Horas.
- Días.
- Semanas.
- Meses.
- Años.
- Fechas exactas.
- Intervalos personalizados.

Ejemplos:
- 15 días antes.
- 1 mes antes.
- 3 meses antes.
- 5 meses antes.
- Repetición cada cierto tiempo.

## 16.2. Elementos supervisables

- Vencimiento de productos.
- Lotes.
- Stock mínimo.
- Productos sin movimiento.
- Deudas.
- Pagos.
- Contratos.
- Documentos.
- Reservas.
- Mantenimiento.
- Renovaciones.
- Pedidos pendientes.
- Actividades programadas.

## 16.3. Configuración

Cada negocio podrá decidir:
- Qué supervisar.
- Qué condición debe cumplirse.
- Cuándo avisar.
- Con cuánta anticipación.
- A quién avisar.
- En qué sucursal.
- Por qué canal.
- Con qué frecuencia.
- Qué prioridad tendrá.
- Qué acción debe realizarse.
- Si se debe escalar a otro responsable.

Canales posibles:
- Notificaciones internas.
- Correo.
- Otros canales mediante integraciones disponibles.

No prometer WhatsApp o SMS sin implementar las integraciones correspondientes.

## 16.4. Ejemplos

Botica:
- Vencimientos a 5, 3 y 1 mes.

Restaurante:
- Insumos perecederos a 15, 7 y 3 días.

Hotel:
- Renovación de contratos a 3 meses y 1 mes.

Distribuidora:
- Deudas a 15, 7 y 1 día.

Taller:
- Mantenimiento por fecha o kilometraje.

La configuración debe poder modificarse sin contratar un técnico.

Evitar notificaciones duplicadas, excesivas o contradictorias.

Mantener registro de envío, lectura, atención y resolución.

---

# 17. HARDWARE Y DISPOSITIVOS

DARREV no debe obligar a comprar hardware innecesario.

Debe poder trabajar desde:
- Celular.
- Tablet.
- Laptop.
- Computadora.

Según el negocio, puede necesitar:
- Impresoras térmicas de 58 mm y 80 mm.
- Impresoras A4.
- Impresoras de etiquetas.
- Impresoras de cocina.
- Lectores de códigos de barras.
- Balanzas.
- Cajones de dinero.
- Pantallas de cocina.
- Equipos especializados.

Conexiones:
- USB.
- Bluetooth.
- Ethernet.
- Wi-Fi.

La compatibilidad depende del modelo, sistema operativo, conexión, drivers y SDK.

No prometer compatibilidad universal.

Debe existir una capacidad transversal de Hardware & Device Integration.

El cliente podrá identificar:
- Equipos que ya posee.
- Equipos compatibles.
- Equipos recomendados.
- Equipos opcionales.
- Equipos requeridos para determinados procesos.

---

# 18. VEHÍCULOS Y GPS: ALCANCE

En la etapa inicial se puede contemplar administración básica de vehículos:

- Placa.
- Marca.
- Modelo.
- Año.
- Tipo.
- Responsable.
- Conductor asignado opcional.
- Kilometraje manual.
- Combustible.
- Gastos.
- Mantenimiento básico.
- Registro manual de salidas y llegadas.

No implementar inicialmente:
- Seguimiento GPS.
- Historial automático de recorridos.
- Velocidad y paradas.
- Geocercas.
- Alertas de movimiento.
- Integración de dispositivos GPS.
- Optimización automática de rutas.
- Mantenimiento predictivo.
- Telemetría.
- Sensores.
- Gestión avanzada de flotas.

Estas capacidades quedan aplazadas hasta que exista demanda, presupuesto y capacidad técnica.

---

# 19. DISTRIBUIDORAS: CASO DE REFERENCIA

Se ha definido conceptualmente un paquete provisional llamado Gestión Comercial y Distribución / DARREV Distribution.

Caso de ejemplo:
- Cinco o más sucursales.
- Diez o más usuarios.
- Tres o más almacenes.
- Ventas mayoristas y minoristas.
- Inventario.
- Compras.
- Caja.
- Reportes.
- Clientes.
- Trabajadores.
- Entregas.
- Códigos de barras.

Capacidades esenciales:
- Organización.
- Sucursales.
- Almacenes.
- Usuarios.
- Roles.
- Permisos.
- Inventario.
- Productos.
- Compras.
- Proveedores.
- Ventas.
- Pedidos.
- Pagos.
- Caja.
- Clientes.
- Entregas.
- Reportes.
- Auditoría.

Las ventas y pedidos son dependencias esenciales para completar el flujo comercial, aunque no aparezcan como un módulo adicional seleccionado.

Considerar:
- Venta al contado.
- Crédito opcional.
- Precios mayoristas.
- Precios minoristas.
- Precios por cliente.
- Adelantos.
- Pagos parciales.
- Entregas.
- Recojo.
- Transferencias de almacén.
- Liquidaciones periódicas.

No asumir que todas las distribuidoras tienen las mismas necesidades.

Pendientes particulares:
- Una o varias razones sociales.
- Crédito comercial.
- Reparto propio o externo.
- Condiciones de liquidación.

---

# 20. ARQUITECTURA EMPRESARIAL Y TECNOLÓGICA

## 20.1. Decisiones conceptuales

- Modular Monolith inicial.
- DDD pragmático.
- Clean Architecture / Hexagonal Architecture.
- API-First.
- REST/OpenAPI.
- Event-Driven selectivo.
- Multi-Tenant para servicios centrales.
- Aislamiento lógico dedicado por cliente en el Data Plane.
- Disponibilidad equilibrada.
- Sin funcionamiento offline inicialmente.
- Infraestructura dedicada lógica por cliente, no necesariamente un servidor físico exclusivo.

No comenzar con microservicios.

La separación en servicios se evaluará cuando exista una razón técnica y económica concreta.

## 20.2. Control Plane

Administrará la plataforma:

- Customer Management.
- Tenant Management.
- Product Catalog.
- Business Configurator.
- Subscription Management.
- Billing & Payments.
- Provisioning.
- Identity Management.
- License Management.
- Monitoring.
- Support Management.
- Audit Management.
- Administración interna DARREV.

## 20.3. Data Plane

Administrará los entornos operativos de los negocios:

- Aplicación.
- Base de datos.
- Credenciales.
- Archivos.
- Backups.
- Monitoreo.
- Configuración.
- Operaciones.

Cada cliente debe tener separación de datos y credenciales.

El Control Plane no debe ser un punto de dependencia permanente para todas las operaciones diarias de los negocios.

Si el Control Plane falla, los entornos existentes deben continuar operando dentro de las capacidades que tengan disponibles.

## 20.4. Infraestructura dedicada

La palabra dedicated se refiere inicialmente a aislamiento lógico.

No significa desplegar un VPS físico por cada negocio.

En la etapa inicial:
- Puede existir infraestructura física compartida.
- Cada cliente tendrá aislamiento lógico.
- Se separarán bases de datos y credenciales.
- Se limitarán recursos.
- Se monitoreará consumo.

Más adelante, clientes de uso elevado podrán migrar a recursos físicos dedicados.

---

# 21. STACK TECNOLÓGICO PROPUESTO

Las tecnologías son decisiones de referencia que deben verificarse al implementar.

## Frontend

- Next.js.
- React.
- TypeScript.
- Tailwind CSS.
- shadcn/ui.
- Radix UI.
- Lucide.
- React Hook Form.
- Zod.
- TanStack Table.
- TanStack Query.
- Zustand cuando sea necesario.

## Backend

- Java LTS.
- Spring Boot.
- Spring Security.
- REST API.
- OpenAPI.
- JPA/Hibernate.
- JDBC o jOOQ para consultas complejas.
- Flyway.

## Datos

- PostgreSQL.
- Redis cuando exista necesidad real.

## Infraestructura

- Docker.
- Docker Compose.
- Nginx o Traefik.
- GitHub Actions.
- Cloudflare.

## Mensajería

RabbitMQ u otra solución cuando exista una necesidad justificada de procesamiento asíncrono.

## Observabilidad

- OpenTelemetry.
- Prometheus.
- Grafana.
- Loki.
- Sentry.
- Alertmanager.

## Pruebas

- JUnit.
- Mockito.
- Testcontainers.
- Vitest.
- Playwright.
- k6.
- OWASP ZAP.
- Trivy.
- SonarQube Community.

No instalar todas las herramientas de inmediato. Elegir según necesidades y presupuesto.

---

# 22. INFRAESTRUCTURA INICIAL

Proveedores previstos:

**Namecheap**
- Registro de dominios.
- Renovaciones.

**Cloudflare**
- DNS.
- Proxy.
- Protección.
- TLS/HTTPS.
- Caché.
- Reglas de seguridad.
- Distribución de contenido público.
- Object Storage mediante R2.

**Contabo**
- VPS.
- Aplicaciones.
- Backend.
- Base de datos.
- Servicios de infraestructura.

## 22.1. Distribución conceptual

Contabo VPS:
- Next.js.
- Spring Boot.
- API.
- Control Plane inicial.
- Data Plane inicial.
- PostgreSQL.
- Redis si es necesario.
- Servicios auxiliares.

Cloudflare:
- DNS.
- Protección.
- Caché.
- CDN.
- R2.

No exponer públicamente PostgreSQL, Redis ni paneles administrativos.

## 22.2. Dominios tentativos

- darrev.com.
- www.darrev.com.
- app.darrev.com.
- admin.darrev.com.
- api.darrev.com.
- status.darrev.com.
- docs.darrev.com.

Los nombres deben verificarse antes de contratar o configurar.

## 22.3. Almacenamiento

Separar:

PostgreSQL:
- Organizaciones.
- Usuarios.
- Productos.
- Clientes.
- Ventas.
- Compras.
- Pagos.
- Inventario.
- Reservas.
- Configuración.
- Auditoría.

Cloudflare R2:
- Fotografías.
- Documentos.
- PDF.
- Adjuntos.
- Archivos privados.
- Archivos públicos.

Backups:
- Copias independientes de bases de datos.
- Copias de archivos importantes.
- Retención.
- Cifrado.
- Pruebas de restauración.

Decisión recomendada:
Cloudflare R2 Standard como almacenamiento principal de objetos.

No contratar inicialmente Cloudflare R2 y Contabo Object Storage simultáneamente sin una necesidad económica u operativa demostrada.

R2 no sustituye las copias de seguridad.

---

# 23. CAPACIDAD, RENDIMIENTO Y ESCALABILIDAD

Un requisito fundamental es evitar que un negocio consuma tantos recursos que afecte a los demás.

Problema conocido: noisy neighbor.

Una empresa con importaciones grandes, consultas pesadas o miles de operaciones puede consumir CPU, RAM, disco, IOPS y conexiones.

Protecciones:

- Límites de CPU.
- Límites de RAM.
- Connection pooling.
- Límites de conexiones.
- Rate limiting.
- Índices.
- Consultas optimizadas.
- Paginación.
- Timeouts.
- Colas para tareas pesadas.
- Caché.
- Monitoreo.
- Pruebas de carga.
- Cuotas.
- Aislamiento de procesos.

## 23.1. Crecimiento

Etapa 1:
Un VPS inicial, aislamiento lógico y límites.

Etapa 2:
Segundo VPS y distribución de clientes.

Etapa 3:
Grupos de capacidad o Cells.

Etapa 4:
Más servidores, redundancia y alta disponibilidad.

Etapa 5:
Infraestructura dedicada para clientes de alto consumo.

No establecer una cantidad fija de clientes por VPS sin pruebas reales.

Una distribuidora con quince usuarios puede consumir más recursos que varios negocios pequeños.

## 23.2. Disponibilidad

La configuración inicial es balanced:
- Infraestructura sostenible.
- Redundancia progresiva.
- No prometer alta disponibilidad que todavía no existe.
- Identificar puntos únicos de fallo.
- Planificar recuperación.

No existe modo offline en el alcance inicial.

---

# 24. MONITOREO, LOGS, BUGS E INCIDENCIAS

DARREV necesita supervisión técnica y operativa.

Área interna provisional: Operations & Reliability Management.

Diferencias:

**Logs:** registran acontecimientos técnicos.

**Bugs:** defectos del software.

**Incidencias:** problemas que afectan al servicio o cliente.

**Auditoría:** quién realizó qué acción y cuándo.

**Trazas:** recorrido de una operación por diferentes componentes.

**Métricas:** estado y rendimiento de infraestructura y aplicaciones.

## 24.1. Panel interno

Debe contemplar:
- Infraestructura.
- CPU.
- RAM.
- Disco.
- Red.
- PostgreSQL.
- Aplicaciones.
- Servicios.
- Logs.
- Errores.
- Bugs.
- Incidencias.
- Despliegues.
- Backups.
- Seguridad.
- Disponibilidad.

## 24.2. Severidad

- P1: crítica.
- P2: alta.
- P3: media.
- P4: baja.

Ciclo:
Detectada → Registrada → Investigada → Asignada → Corrección → Pruebas → Resuelta → Cerrada.

Herramientas de referencia:
- Sentry.
- Grafana.
- OpenTelemetry.
- Prometheus.
- Loki.
- Alertmanager.
- GitHub Issues/Projects.
- Better Stack opcional.

La observabilidad debe evolucionar para no depender exclusivamente del VPS principal.

---

# 25. SEGURIDAD, CALIDAD Y NORMATIVA

La seguridad debe incorporarse desde el diseño.

Principios:
- Least Privilege.
- Defense in Depth.
- Secure by Design.
- Secure by Default.
- Separación de datos.
- Cifrado.
- Auditoría.
- Gestión de secretos.
- Gestión de sesiones.
- Autenticación segura.
- Control de permisos.
- Protección de APIs.
- Backups.
- Recuperación.
- Actualizaciones.

## 25.1. Referencias técnicas

- ISO 9001.
- ISO/IEC 25010.
- ISO/IEC 12207.
- ISO/IEC 29148.
- ISO/IEC 27001.
- ISO/IEC 27002.
- ISO/IEC 27005.
- ISO 22301.
- ISO/IEC 20000-1.
- COBIT 2019.
- ITIL 4.
- NIST CSF.
- CIS Controls.
- OWASP Top 10.
- OWASP ASVS.
- OWASP API Security Top 10.

No buscar certificarse en todos los estándares desde el comienzo.

Utilizarlos como referencias según alcance, presupuesto y madurez.

## 25.2. Normativa peruana

Evaluar:
- Ley 29733, protección de datos personales.
- Reglamento vigente, incluyendo D.S. 016-2024-JUS.
- Ley 29571, protección al consumidor.
- Ley 27269, firmas y certificados digitales.
- Ley 30096, delitos informáticos.
- Normas SUNAT.
- Normas sectoriales aplicables.

Verificar vigencia y contar con asesoría legal y contable cuando corresponda.

---

# 26. EXPERIENCIA DE USUARIO Y DISEÑO

DARREV no debe parecer un sistema antiguo, plano, repetitivo o improvisado.

La experiencia debe ser:
- Profesional.
- Moderna.
- Intuitiva.
- Atractiva.
- Funcional.
- Interactiva.
- Responsive.
- Accesible.
- Personalizable.
- Coherente.

Referencias de calidad visual y experiencia:
- Linear.
- Stripe.
- Vercel.
- Apple.

No copiar diseños; utilizar referencias para evaluar calidad.

## 26.1. Design System

Definir:
- Colores.
- Tipografía.
- Espaciado.
- Componentes.
- Iconografía.
- Tablas.
- Formularios.
- Navegación.
- Modales.
- Notificaciones.
- Estados.
- Interacciones.
- Responsive.
- Accesibilidad.

Evitar:
- Uso excesivo de tarjetas.
- Degradados sin propósito.
- Sombras innecesarias.
- Dashboards repetitivos.
- Formularios confusos.
- Interfaces saturadas.

## 26.2. Personalización visual

Diferentes niveles:
1. Plataforma: Design System.
2. Producto: identidad sectorial.
3. Organización: logo, colores, preferencias.
4. Sucursal: preferencias operativas.
5. Usuario: panel, filtros y accesos.

No permitir personalizaciones que rompan la seguridad o integridad.

## 26.3. Calidad de experiencia

Evaluar:
- UI Design System.
- UX.
- Visual Design.
- Motion.
- Personalization.
- Role-Based Experience.
- Responsive.
- Accessibility.
- Functional Quality.
- Performance.
- Reliability.
- Onboarding.
- Security.
- Privacy.
- Continuous Improvement.

---

# 27. FUNCIONALIDADES QUE NO DEBEN IMPLEMENTARSE TODAVÍA

El proyecto no debe intentar resolver todos los problemas empresariales desde el primer día.

Dejar para etapas futuras:

- Microservicios generalizados.
- Kubernetes.
- Infraestructura física exclusiva por cada cliente.
- GPS avanzado.
- Geocercas.
- Telemetría.
- Optimización automática de rutas.
- Mantenimiento predictivo.
- IA avanzada.
- Business Studio completo.
- Automatizaciones complejas.
- Ecosistema abierto de extensiones.
- Gestión avanzada de flotas.
- Capacidades corporativas complejas.
- Aplicaciones nativas cuando todavía no exista necesidad.
- Integraciones que no tengan demanda comprobada.

No desarrollar una funcionalidad solo porque técnicamente sea posible.

Evaluar demanda, costo, beneficio, riesgos y capacidad operativa.

---

# 28. ROADMAP GENERAL

## Fase 1. Fundamentos

- Modelo empresarial.
- Arquitectura.
- Identidad.
- Organizaciones.
- Usuarios.
- Permisos.
- Suscripciones.
- Configuración.
- Seguridad.
- Infraestructura.
- Monitoreo.
- Backups.

## Fase 2. Primer producto y MVP

Elegir uno o pocos sectores con demanda comprobable.

Desarrollar únicamente:
- Operaciones esenciales.
- Datos esenciales.
- Formularios.
- Permisos.
- Reportes básicos.
- Configuración.
- Onboarding.

Validar con negocios reales.

## Fase 3. Comercialización

- Registro.
- Contratación.
- Pagos.
- Provisionamiento.
- Configuración guiada.
- Soporte.
- Capacitación.

## Fase 4. Expansión de capacidades

- Más módulos.
- Más sectores.
- Más integraciones.
- Alertas avanzadas.
- Personalización.
- Automatizaciones según demanda.

## Fase 5. Escalabilidad

- Distribución de clientes.
- Más VPS.
- Redundancia.
- Alta disponibilidad.
- Recuperación ante desastres.
- Optimización.

## Fase 6. Expansión empresarial

- Empresas medianas.
- Grupos empresariales.
- Capacidades avanzadas.
- Recursos dedicados cuando se justifiquen.

## Fase 7. Expansión internacional

Evaluar otros países, normativas, monedas, idiomas, tributación e integraciones.

---

# 29. DECISIONES CONFIRMADAS Y PENDIENTES

## 29.1. Confirmadas conceptualmente

- Empresa tecnológica SaaS B2B.
- Mercado inicial peruano.
- Emprendedores, microempresas y pequeñas empresas como prioridad.
- Empresas medianas progresivamente.
- Grandes corporaciones fuera del inicio.
- Ecosistema de productos especializados.
- Núcleo tecnológico compartido.
- Modelo modular.
- Personalización funcional y visual.
- El negocio decide cómo organizarse.
- Configuración guiada.
- Propuesta personalizada antes de activar.
- Cliente puede aceptar, modificar o rechazar recomendaciones.
- No obligar a contratar todo.
- No obligar a reemplazar sistemas externos.
- No exigir hardware innecesario.
- Identidad centralizada.
- Separación entre usuario, organización, membresía, rol y permiso.
- Control Plane y Data Plane.
- Monolito modular inicial.
- Arquitectura de disponibilidad balanced.
- Sin modo offline inicialmente.
- Aislamiento dedicado lógico por cliente.
- Namecheap, Cloudflare y Contabo como proveedores previstos.
- Cloudflare R2 como almacenamiento de objetos recomendado.
- Alertas configurables.
- GPS avanzado aplazado.
- Infraestructura escalable progresivamente.
- Calidad visual y funcional profesional.
- No desarrollar todo desde el comienzo.

## 29.2. Pendientes de decisión

1. Nombre comercial definitivo de cada producto.
2. Selección de los primeros dos o tres sectores.
3. MVP exacto.
4. Funcionalidades incluidas en cada plan.
5. Precios y límites.
6. Arquitectura física inicial exacta.
7. Tamaño del VPS y presupuesto.
8. Política de backups.
9. Objetivos RPO y RTO.
10. Política de retención de datos.
11. Modelo detallado de permisos.
12. Configuración de varias razones sociales.
13. Modelo de crédito y liquidaciones.
14. Modelo completo de alertas.
15. Modelo de integraciones.
16. Compatibilidad de hardware.
17. Catálogo de campos por sector.
18. Personalización avanzada.
19. Procedimiento de soporte.
20. Política de privacidad y condiciones comerciales.

No tratar estos puntos como decisiones definitivas.

---

# 30. CÓMO DEBE TRABAJAR CLAUDE CODE CON ESTE PROYECTO

Claude debe actuar como un equipo multidisciplinario de análisis y desarrollo, considerando los siguientes roles:

- Business Analyst.
- Product Manager.
- Software Architect.
- UX/UI Designer.
- Backend Engineer.
- Frontend Engineer.
- Database Architect.
- DevOps Engineer.
- Security Engineer.
- QA Engineer.
- SRE.
- Technical Writer.

## 30.1. Primera tarea solicitada

No programar todavía.

Realizar primero:

1. Análisis integral del documento.
2. Identificación de conceptos y dominios.
3. Detección de contradicciones.
4. Separación de decisiones y pendientes.
5. Propuesta de estructura del repositorio.
6. Propuesta de arquitectura lógica.
7. Propuesta de arquitectura de datos.
8. Identificación de dependencias.
9. Evaluación de riesgos.
10. Propuesta de fases de implementación.

## 30.2. Entregables iniciales

Preparar progresivamente:

- Visión del producto.
- Business Model Canvas.
- Product Strategy.
- Product Requirements Document.
- Software Requirements Specification.
- Domain Model.
- Bounded Contexts.
- Arquitectura C4.
- Modelo de datos.
- Matriz de roles y permisos.
- Catálogo de productos.
- Catálogo de módulos.
- Catálogo de capacidades.
- Catálogo de integraciones.
- Catálogo de hardware.
- Roadmap.
- Estrategia de pruebas.
- Estrategia de seguridad.
- Estrategia de infraestructura.
- Estrategia de despliegue.
- Manual de operación.

No elaborar todos los documentos de golpe si faltan decisiones. Identificar primero qué información es necesaria.

## 30.3. Reglas para el futuro desarrollo

- Código fuente en inglés.
- Explicaciones y comunicación en español.
- Código modular y mantenible.
- Nombres claros y consistentes.
- Pruebas automatizadas.
- Migraciones de base de datos controladas.
- Documentación.
- Logs estructurados.
- Trazabilidad.
- Manejo de errores.
- Seguridad.
- Auditoría.
- Versionado.
- CI/CD.
- Revisión antes de desplegar.

No generar complejidad innecesaria.

---

# 31. PRINCIPIO FINAL DE DARREV

DARREV no debe limitarse a vender un sistema con funciones predeterminadas.

Debe ofrecer una plataforma empresarial capaz de comprender las necesidades de cada negocio, recomendar una configuración apropiada y permitir que el cliente la adapte a su propia manera de trabajar.

Un negocio puede comenzar con pocas funcionalidades y ampliar su entorno conforme crece.

Otro negocio del mismo sector puede necesitar una configuración completamente distinta.

DARREV debe compartir tecnología, capacidades y componentes, sin imponer una única forma de operar.

**La simplicidad debe estar en la experiencia del cliente; la flexibilidad y solidez deben estar en la arquitectura.**

**El negocio decide cómo trabajar. DARREV proporciona las herramientas para hacerlo posible.**

---

**FIN DEL DOCUMENTO MAESTRO — DARREV GROUP**
