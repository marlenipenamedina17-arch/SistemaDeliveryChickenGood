import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.*;
import java.util.Locale;

/** Resumen de ventas del día y productos más vendidos. */
public class PanelReportes extends JPanel implements Recargable {

    private final JLabel lblVentas = new JLabel("S/ 0.00");
    private final JLabel lblPedidos = new JLabel("0");
    private final JLabel lblPendientes = new JLabel("0");
    private final DefaultTableModel top = Util.modeloNoEditable("Producto", "Unidades vendidas", "Ingresos (S/)");

    public PanelReportes() {
        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel tarjetas = new JPanel(new GridLayout(1, 3, 12, 0));
        tarjetas.add(tarjeta("Ventas de hoy", lblVentas));
        tarjetas.add(tarjeta("Pedidos de hoy", lblPedidos));
        tarjetas.add(tarjeta("Pedidos por entregar", lblPendientes));
        add(tarjetas, BorderLayout.NORTH);

        JTable tabla = new JTable(top);
        tabla.setRowHeight(24);
        JScrollPane sp = new JScrollPane(tabla);
        sp.setBorder(BorderFactory.createTitledBorder("Productos más vendidos"));
        add(sp, BorderLayout.CENTER);

        JButton btn = new JButton("Actualizar");
        btn.addActionListener(e -> recargar());
        JPanel sur = new JPanel(new FlowLayout(FlowLayout.LEFT));
        sur.add(btn);
        add(sur, BorderLayout.SOUTH);

        recargar();
    }

    private JPanel tarjeta(String titulo, JLabel valor) {
        valor.setFont(valor.getFont().deriveFont(Font.BOLD, 26f));
        valor.setHorizontalAlignment(SwingConstants.CENTER);
        JPanel p = new JPanel(new BorderLayout());
        p.setBorder(BorderFactory.createTitledBorder(titulo));
        p.add(valor, BorderLayout.CENTER);
        return p;
    }

    @Override
    public void recargar() {
        try (Connection cn = ConexionBD.getConexion();
             Statement st = cn.createStatement()) {
            try (ResultSet rs = st.executeQuery(
                    "SELECT ISNULL(SUM(Total), 0), COUNT(*) FROM Pedidos "
                    + "WHERE Estado <> 'Cancelado' AND CAST(Fecha AS DATE) = CAST(GETDATE() AS DATE)")) {
                rs.next();
                lblVentas.setText(String.format(Locale.US, "S/ %.2f", rs.getDouble(1)));
                lblPedidos.setText(String.valueOf(rs.getInt(2)));
            }
            try (ResultSet rs = st.executeQuery(
                    "SELECT COUNT(*) FROM Pedidos WHERE Estado IN ('Pendiente', 'En camino')")) {
                rs.next();
                lblPendientes.setText(String.valueOf(rs.getInt(1)));
            }
            Util.cargar(top,
                    "SELECT TOP 10 pr.Nombre, SUM(d.Cantidad), SUM(d.Subtotal) FROM DetallePedido d "
                    + "JOIN Pedidos p ON p.IdPedido = d.IdPedido "
                    + "JOIN Productos pr ON pr.IdProducto = d.IdProducto "
                    + "WHERE p.Estado <> 'Cancelado' GROUP BY pr.Nombre ORDER BY SUM(d.Cantidad) DESC");
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }
}
