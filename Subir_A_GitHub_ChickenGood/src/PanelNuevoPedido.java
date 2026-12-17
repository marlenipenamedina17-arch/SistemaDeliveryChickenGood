import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.*;
import java.util.Locale;

/** Registro de una venta delivery: cliente + productos del carrito. */
public class PanelNuevoPedido extends JPanel implements Recargable {

    private final JComboBox<Util.Item> cbCliente = new JComboBox<>();
    private final JComboBox<Util.Item> cbProducto = new JComboBox<>();
    private final JSpinner spCantidad = new JSpinner(new SpinnerNumberModel(1, 1, 100, 1));
    private final JLabel lblPrecio = new JLabel("Precio: S/ 0.00");
    private final JLabel lblTotal = new JLabel("Total: S/ 0.00");
    private final DefaultTableModel carrito = Util.modeloNoEditable("ID", "Producto", "Cant.", "Precio", "Subtotal");
    private final JTable tabla = new JTable(carrito);

    public PanelNuevoPedido() {
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel fila1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        fila1.add(new JLabel("Cliente:"));
        cbCliente.setPreferredSize(new Dimension(420, 26));
        fila1.add(cbCliente);

        JButton btnAgregar = new JButton("Agregar al pedido");
        JPanel fila2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        fila2.add(new JLabel("Producto:"));
        cbProducto.setPreferredSize(new Dimension(240, 26));
        fila2.add(cbProducto);
        fila2.add(lblPrecio);
        fila2.add(new JLabel("Cantidad:"));
        fila2.add(spCantidad);
        fila2.add(btnAgregar);

        JPanel norte = new JPanel(new GridLayout(2, 1));
        norte.add(fila1);
        norte.add(fila2);
        add(norte, BorderLayout.NORTH);

        tabla.setRowHeight(24);
        add(new JScrollPane(tabla), BorderLayout.CENTER);

        JButton btnQuitar = new JButton("Quitar seleccionado");
        JButton btnRegistrar = new JButton("Registrar pedido");
        lblTotal.setFont(lblTotal.getFont().deriveFont(Font.BOLD, 18f));
        JPanel sur = new JPanel(new BorderLayout());
        JPanel izq = new JPanel(new FlowLayout(FlowLayout.LEFT));
        izq.add(btnQuitar);
        JPanel der = new JPanel(new FlowLayout(FlowLayout.RIGHT, 14, 4));
        der.add(lblTotal);
        der.add(btnRegistrar);
        sur.add(izq, BorderLayout.WEST);
        sur.add(der, BorderLayout.EAST);
        add(sur, BorderLayout.SOUTH);

        cbProducto.addActionListener(e -> {
            Util.Item p = (Util.Item) cbProducto.getSelectedItem();
            lblPrecio.setText(String.format(Locale.US, "Precio: S/ %.2f", p == null ? 0 : p.precio));
        });
        btnAgregar.addActionListener(e -> agregar());
        btnQuitar.addActionListener(e -> {
            int f = tabla.getSelectedRow();
            if (f >= 0) {
                carrito.removeRow(f);
                actualizarTotal();
            }
        });
        btnRegistrar.addActionListener(e -> registrar());

        recargar();
    }

    @Override
    public void recargar() {
        try {
            Util.cargarItems(cbCliente, "SELECT IdCliente, Nombre + ' - ' + Direccion, 0 FROM Clientes ORDER BY Nombre");
            Util.cargarItems(cbProducto, "SELECT IdProducto, Nombre, Precio FROM Productos WHERE Stock > 0 ORDER BY Nombre");
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void agregar() {
        Util.Item p = (Util.Item) cbProducto.getSelectedItem();
        if (p == null) {
            Util.aviso(this, "No hay productos disponibles.");
            return;
        }
        int cant = (Integer) spCantidad.getValue();
        for (int i = 0; i < carrito.getRowCount(); i++) {
            if (((Number) carrito.getValueAt(i, 0)).intValue() == p.id) {
                int nueva = ((Number) carrito.getValueAt(i, 2)).intValue() + cant;
                carrito.setValueAt(nueva, i, 2);
                carrito.setValueAt(Util.redondear(nueva * p.precio), i, 4);
                actualizarTotal();
                return;
            }
        }
        carrito.addRow(new Object[]{p.id, p.texto, cant, p.precio, Util.redondear(cant * p.precio)});
        actualizarTotal();
    }

    private double total() {
        double t = 0;
        for (int i = 0; i < carrito.getRowCount(); i++) t += ((Number) carrito.getValueAt(i, 4)).doubleValue();
        return Util.redondear(t);
    }

    private void actualizarTotal() {
        lblTotal.setText(String.format(Locale.US, "Total: S/ %.2f", total()));
    }

    private void registrar() {
        Util.Item cliente = (Util.Item) cbCliente.getSelectedItem();
        if (cliente == null) {
            Util.aviso(this, "Registre un cliente primero.");
            return;
        }
        if (carrito.getRowCount() == 0) {
            Util.aviso(this, "Agregue al menos un producto.");
            return;
        }
        try (Connection cn = ConexionBD.getConexion()) {
            cn.setAutoCommit(false);
            try {
                int idPedido = 0;
                try (PreparedStatement ps = cn.prepareStatement(
                        "INSERT INTO Pedidos (IdCliente, Total) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, cliente.id);
                    ps.setDouble(2, total());
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        rs.next();
                        idPedido = rs.getInt(1);
                    }
                }
                try (PreparedStatement det = cn.prepareStatement(
                        "INSERT INTO DetallePedido (IdPedido, IdProducto, Cantidad, Precio, Subtotal) VALUES (?,?,?,?,?)");
                     PreparedStatement stock = cn.prepareStatement(
                             "UPDATE Productos SET Stock = Stock - ? WHERE IdProducto = ? AND Stock >= ?")) {
                    for (int i = 0; i < carrito.getRowCount(); i++) {
                        int idProd = ((Number) carrito.getValueAt(i, 0)).intValue();
                        int cant = ((Number) carrito.getValueAt(i, 2)).intValue();
                        double precio = ((Number) carrito.getValueAt(i, 3)).doubleValue();
                        double sub = ((Number) carrito.getValueAt(i, 4)).doubleValue();

                        stock.setInt(1, cant);
                        stock.setInt(2, idProd);
                        stock.setInt(3, cant);
                        if (stock.executeUpdate() == 0) {
                            throw new SQLException("Stock insuficiente para: " + carrito.getValueAt(i, 1));
                        }
                        det.setInt(1, idPedido);
                        det.setInt(2, idProd);
                        det.setInt(3, cant);
                        det.setDouble(4, precio);
                        det.setDouble(5, sub);
                        det.executeUpdate();
                    }
                }
                cn.commit();
                Util.aviso(this, "Pedido N° " + idPedido + " registrado correctamente.");
                carrito.setRowCount(0);
                actualizarTotal();
                recargar();
            } catch (SQLException ex) {
                cn.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            Util.error(this, ex);
        }
    }
}
