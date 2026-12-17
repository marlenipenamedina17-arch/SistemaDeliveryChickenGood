import javax.swing.*;
import java.awt.*;

/** Ventana principal con todas las pestañas del sistema. */
public class FrmPrincipal extends JFrame {

    public FrmPrincipal() {
        setTitle("Sistema de Ventas Delivery - Chicken Good");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1000, 650);
        setLocationRelativeTo(null);

        JLabel titulo = new JLabel("  Chicken Good - Sistema de Ventas Delivery");
        titulo.setFont(titulo.getFont().deriveFont(Font.BOLD, 22f));
        titulo.setForeground(Color.WHITE);
        titulo.setOpaque(true);
        titulo.setBackground(new Color(200, 80, 20));
        titulo.setPreferredSize(new Dimension(100, 52));

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Nuevo pedido", new PanelNuevoPedido());
        tabs.addTab("Seguimiento", new PanelSeguimiento());
        tabs.addTab("Productos", new PanelCrud("Productos", "IdProducto",
                new String[]{"Nombre", "Categoría", "Precio (S/)", "Stock"},
                new String[]{"Nombre", "Categoria", "Precio", "Stock"},
                new char[]{'T', 'T', 'D', 'I'}));
        tabs.addTab("Clientes", new PanelCrud("Clientes", "IdCliente",
                new String[]{"Nombre", "Teléfono", "Dirección"},
                new String[]{"Nombre", "Telefono", "Direccion"},
                new char[]{'T', 'T', 'T'}));
        tabs.addTab("Repartidores", new PanelCrud("Repartidores", "IdRepartidor",
                new String[]{"Nombre", "Teléfono"},
                new String[]{"Nombre", "Telefono"},
                new char[]{'T', 'T'}));
        tabs.addTab("Reportes", new PanelReportes());

        // Al abrir una pestaña se actualizan sus datos
        tabs.addChangeListener(e -> {
            Component c = tabs.getSelectedComponent();
            if (c instanceof Recargable r) r.recargar();
        });

        setLayout(new BorderLayout());
        add(titulo, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);
    }
}
