# Sistema de Ventas Delivery - Chicken Good

Java Swing + SQL Server. Abrir en IntelliJ IDEA.

## Pasos (Escritorio - IntelliJ IDEA)
1. En SQL Server Management Studio ejecutar `sql/BDDeliveryChickenGood.sql`.
2. En IntelliJ: File > Open > seleccionar `pom.xml` > "Open as Project" (descarga el driver solo).
3. Usar JDK 17 o superior (File > Project Structure > SDK).
4. Configurar `.env` (copiando `.env.example`) o variables de entorno `DB_USER` y `DB_PASSWORD`.
5. Ejecutar `Main` (escritorio) o `ServidorWeb` (web).

## Levantar y compartir en la Web
1. **Desde tu PC (con SQL Server):** ejecuta `iniciar-web.bat` (abre `http://localhost:8080/marleny-pena` y tu enlace Wi-Fi) y luego `compartir-publico.bat` para obtener un enlace público HTTPS instantáneo con Cloudflare Tunnel.
2. **Despliegue permanente 24/7 en la nube (Render.com gratis — funciona incluso con tu PC apagada):**
   - El proyecto ya incluye `Dockerfile`, `render.yaml` y base de datos embebida H2 (`DB_MODE=h2`).
   - Sube la carpeta `SistemaDeliveryChickenGood` a un repositorio en GitHub.
   - En https://dashboard.render.com elige **New + > Blueprint**, conecta tu repositorio y haz clic en **Apply**.
   - Render compila el `Dockerfile` automáticamente y te da tu enlace HTTPS permanente 24/7 (ej. `https://chickengood-marleny-pena.onrender.com/marleny-pena`).

Si SQL Server no está en `localhost:1433`, cambiar `DB_URL` en `.env` o `ConexionBD.java`.

## Acceso inicial (Super Administrador)
- **Usuario:** `superadmin`
- **Contraseña inicial:** `SuperAdmin123!` (se recomienda cambiarla desde el botón **Cambiar clave** tras el primer ingreso).

Si ya habías ejecutado el script SQL anteriormente, al iniciar `Main` el sistema creará/actualizará automáticamente las tablas `Usuarios` (con `ExpiraEn`) y `LicenciaSistema`, junto con la cuenta `superadmin`.

## Roles y módulos
- **SUPERADMIN:** acceso total, incluidas las pestañas **Usuarios** y **Periodo de prueba**. Siempre puede ingresar incluso cuando el periodo de prueba está vencido.
- **ADMIN:** Nuevo pedido, Seguimiento, Productos, Clientes, Repartidores y Reportes.
- **OPERADOR:** Nuevo pedido, Seguimiento y Clientes.

## Permisos temporales y periodo de prueba
El Super Administrador puede controlar el acceso temporal de dos formas:
1. **Periodo de prueba general del sistema (pestaña `Periodo de prueba`):** activar una prueba de 7, 15, 30 o N días para todo el sistema, extenderla o pasar a licencia permanente. Al vencer, los usuarios `ADMIN` y `OPERADOR` quedan bloqueados y solo el `SUPERADMIN` puede ingresar para renovar.
2. **Permiso temporal por usuario (pestaña `Usuarios` y `Periodo de prueba`):** asignar una vigencia de prueba individual (7, 15, 30 o N días) al crear o editar usuarios, extender días, volverlos permanentes o finalizar la prueba inmediatamente.

## Módulos
- Nuevo pedido: cliente + carrito de productos, descuenta stock.
- Seguimiento: asignar repartidor (En camino), marcar Entregado o Cancelar (devuelve stock).
- Productos, Clientes, Repartidores: guardar, actualizar, eliminar.
- Reportes: ventas del día, pedidos por entregar, productos más vendidos.
- Usuarios (solo Super Administrador): gestión de cuentas, roles y vigencias con contraseñas cifradas (PBKDF2).
- Periodo de prueba (solo Super Administrador): control de licencia global y permisos temporales activos.
