# Sistema de Ventas Delivery - Chicken Good

Java Swing + SQL Server. Abrir en IntelliJ IDEA.

## Pasos
1. En SQL Server Management Studio ejecutar `sql/BDDeliveryChickenGood.sql`.
2. En IntelliJ: File > Open > seleccionar `pom.xml` > "Open as Project" (descarga el driver solo).
3. Usar JDK 17 o superior (File > Project Structure > SDK).
4. Run > Edit Configurations > Main > Environment variables:
   `DB_USER=tu_usuario;DB_PASSWORD=tu_clave`
5. Ejecutar `Main`.

Si SQL Server no está en `localhost:1433`, cambiar la URL en `ConexionBD.java`.

## Módulos
- Nuevo pedido: cliente + carrito de productos, descuenta stock.
- Seguimiento: asignar repartidor (En camino), marcar Entregado o Cancelar (devuelve stock).
- Productos, Clientes, Repartidores: guardar, actualizar, eliminar.
- Reportes: ventas del día, pedidos por entregar, productos más vendidos.
