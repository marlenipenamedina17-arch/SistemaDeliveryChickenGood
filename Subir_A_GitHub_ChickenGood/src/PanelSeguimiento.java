import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.*;

/** Seguimiento de pedidos: asignar repartidor, entregar o cancelar. */
public class PanelSeguimiento extends JPanel implements Recargable {

    private final DefaultTableModel pedidos = Util.modeloNoEditable(
            "N°", "Fecha", "Cliente", "Dirección", "Repartidor", "Total (S/)", "Estado");
    private final DefaultTableModel detalle = Util.modeloNoEditable("Producto", "Cant.", "Precio", "Subtotal");
    private final JTable tabla = new JTable(pedidos);
    private final JComboBox<Util.Item> cbRepartidor = new JComboBox<>();

    public PanelSeguimiento() {
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        tabla.setRowHeight(24);
        tabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        JTable tablaDetalle = new JTable(detalle);
        tablaDetalle.setRowHeight(22);

        JScrollPane sp1 = new JScrollPane(tabla);
        JScrollPane sp2 = new JScrollPane(tablaDetalle);
        sp2.setBorder(BorderFactory.createTitledBorder("Detalle del pedido"));
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, sp1, sp2);
        split.setResizeWeight(0.65);
        add(split, BorderLayout.CENTER);

        JButton btnEnviar = new JButton("Enviar pedido");
        JButton btnEntregar = new JButton("Marcar entregado");
        JButton btnCancelar = new JButton("Cancelar pedido");
        JButton btnActualizar = new JButton("Actualizar");
        JPanel sur = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        sur.add(new JLabel("Repartidor disponible:"));
        cbRepartidor.setPreferredSize(new Dimension(170, 26));
        sur.add(cbRepartidor);
        sur.add(btnEnviar);
        sur.add(btnEntregar);
        sur.add(btnCancelar);
        sur.add(btnActualizar);
        add(sur, BorderLayout.SOUTH);

        tabla.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) cargarDetalle();
        });
        btnEnviar.addActionListener(e -> cambiar("ENVIAR"));
        btnEntregar.addActionListener(e -> cambiar("ENTREGAR"));
        btnCancelar.addActionListener(e -> cambiar("CANCELAR"));
        btnActualizar.addActionListener(e -> recargar());

        recargar();
    }

    @Override
    public void recargar() {
        try {
            Util.cargar(pedidos,
                    "SELECT p.IdPedido, p.Fecha, c.Nombre, c.Direccion, ISNULL(r.Nombre, '-'), p.Total, p.Estado "
                    + "FROM Pedidos p JOIN Clientes c ON c.IdCliente = p.IdCliente "
                    + "LEFT JOIN Repartidores r ON r.IdRepartidor = p.IdRepartidor "
                    + "ORDER BY p.IdPedido DESC");
            Util.cargarItems(cbRepartidor,
                    "SELECT IdRepartidor, Nombre, 0 FROM Repartidores WHERE Estado = 'Disponible' ORDER BY Nombre");
            detalle.setRowCount(0);
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void cargarDetalle() {
        int fila = tabla.getSelectedRow();
        if (fila < 0) return;
        try {
            Util.cargar(detalle,
                    "SELECT pr.Nombre, d.Cantidad, d.Precio, d.Subtotal FROM DetallePedido d "
                    + "JOIN Productos pr ON pr.IdProducto = d.IdProducto WHERE d.IdPedido = ?",
                    pedidos.getValueAt(fila, 0));
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void cambiar(String accion) {
        int fila = tabla.getSelectedRow();
        if (fila < 0) {
            Util.aviso(this, "Seleccione un pedido de la tabla.");
            return;
        }
        int id = ((Number) pedidos.getValueAt(fila, 0)).intValue();
        String estado = (String) pedidos.getValueAt(fila, 6);

        try (Connection cn = ConexionBD.getConexion()) {
            cn.setAutoCommit(false);
            try {
                switch (accion) {
                    case "ENVIAR" -> {
                        if (!estado.equals("Pendiente"))
                            throw new SQLException("Solo se puede enviar un pedido en estado Pendiente.");
                        Util.Item r = (Util.Item) cbRepartidor.getSelectedItem();
                        if (r == null) throw new SQLException("No hay repartidores disponibles.");
                        ejecutar(cn, "UPDATE Pedidos SET Estado = 'En camino', IdRepartidor = ? WHERE IdPedido = ?", r.id, id);
                        ejecutar(cn, "UPDATE Repartidores SET Estado = 'En ruta' WHERE IdRepartidor = ?", r.id);
                    }
                    case "ENTREGAR" -> {
                        if (!estado.equals("En camino"))
                            throw new SQLException("Solo se puede entregar un pedido que está En camino.");
                        ejecutar(cn, "UPDATE Repartidores SET Estado = 'Disponible' WHERE IdRepartidor = "
                                + "(SELECT IdRepartidor FROM Pedidos WHERE IdPedido = ?)", id);
                        ejecutar(cn, "UPDATE Pedidos SET Estado = 'Entregado' WHERE IdPedido = ?", id);
                    }
                    case "CANCELAR" -> {
                        if (estado.equals("Entregado") || estado.equals("Cancelado"))
                            throw new SQLException("Este pedido ya no se puede cancelar.");
                        ejecutar(cn, "UPDATE Repartidores SET Estado = 'Disponible' WHERE IdRepartidor = "
                                + "(SELECT IdRepartidor FROM Pedidos WHERE IdPedido = ?)", id);
                        ejecutar(cn, "UPDATE p SET p.Stock = p.Stock + d.Cantidad FROM Productos p "
                                + "JOIN DetallePedido d ON d.IdProducto = p.IdProducto WHERE d.IdPedido = ?", id);
                        ejecutar(cn, "UPDATE Pedidos SET Estado = 'Cancelado' WHERE IdPedido = ?", id);
                    }
                    default -> throw new SQLException("Acción desconocida.");
                }
                cn.commit();
            } catch (SQLException ex) {
                cn.rollback();
                throw ex;
            }
            recargar();
        } catch (SQLException ex) {
            Util.error(this, ex);
        }
    }

    private static void ejecutar(Connection cn, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            ps.executeUpdate();
        }
    }
}
