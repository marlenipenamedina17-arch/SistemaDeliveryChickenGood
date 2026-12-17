import javax.swing.*;
import java.awt.*;
import java.sql.SQLException;
import java.util.Arrays;

/** Ventana principal con pestañas filtradas según el rol del usuario autenticado. */
public class FrmPrincipal extends JFrame {

    private final Usuario sesion;
    private final JLabel lblBannerPrueba = new JLabel("", SwingConstants.CENTER);

    public FrmPrincipal(Usuario sesion) {
        this.sesion = sesion;

        setTitle("Sistema de Ventas Delivery - Chicken Good (" + sesion.rol() + ")");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1040, 680);
        setLocationRelativeTo(null);

        JPanel cabecera = new JPanel(new BorderLayout());
        cabecera.setBackground(new Color(200, 80, 20));
        cabecera.setPreferredSize(new Dimension(100, 52));

        JLabel titulo = new JLabel("  Chicken Good - Sistema de Ventas Delivery");
        titulo.setFont(titulo.getFont().deriveFont(Font.BOLD, 20f));
        titulo.setForeground(Color.WHITE);
        cabecera.add(titulo, BorderLayout.WEST);

        JPanel panelUsuario = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 12));
        panelUsuario.setOpaque(false);

        JLabel lblSesion = new JLabel(sesion.nombre() + " [" + sesion.rol() + "]");
        lblSesion.setFont(lblSesion.getFont().deriveFont(Font.BOLD, 13f));
        lblSesion.setForeground(Color.WHITE);

        JButton btnCambiarClave = new JButton("Cambiar clave");
        JButton btnSalir = new JButton("Cerrar sesión");
        btnCambiarClave.addActionListener(e -> mostrarCambioClave());
        btnSalir.addActionListener(e -> cerrarSesion());

        panelUsuario.add(lblSesion);
        panelUsuario.add(btnCambiarClave);
        panelUsuario.add(btnSalir);
        cabecera.add(panelUsuario, BorderLayout.EAST);

        lblBannerPrueba.setOpaque(true);
        lblBannerPrueba.setFont(lblBannerPrueba.getFont().deriveFont(Font.BOLD, 12.5f));
        lblBannerPrueba.setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
        lblBannerPrueba.setVisible(false);

        JPanel norte = new JPanel(new BorderLayout());
        norte.add(cabecera, BorderLayout.NORTH);
        norte.add(lblBannerPrueba, BorderLayout.SOUTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Nuevo pedido", new PanelNuevoPedido());
        tabs.addTab("Seguimiento", new PanelSeguimiento());
        if (sesion.esAdmin()) {
            tabs.addTab("Productos", new PanelCrud("Productos", "IdProducto",
                    new String[]{"Nombre", "Categoría", "Precio (S/)", "Stock"},
                    new String[]{"Nombre", "Categoria", "Precio", "Stock"},
                    new char[]{'T', 'T', 'D', 'I'}));
        }
        tabs.addTab("Clientes", new PanelCrud("Clientes", "IdCliente",
                new String[]{"Nombre", "Teléfono", "Dirección"},
                new String[]{"Nombre", "Telefono", "Direccion"},
                new char[]{'T', 'T', 'T'}));
        if (sesion.esAdmin()) {
            tabs.addTab("Repartidores", new PanelCrud("Repartidores", "IdRepartidor",
                    new String[]{"Nombre", "Teléfono"},
                    new String[]{"Nombre", "Telefono"},
                    new char[]{'T', 'T'}));
            tabs.addTab("Reportes", new PanelReportes());
        }
        if (sesion.esSuperAdmin()) {
            tabs.addTab("Usuarios", new PanelUsuarios(sesion));
            tabs.addTab("Periodo de prueba", new PanelLicencia(this::actualizarBannerPrueba));
        }

        // Al abrir una pestaña se valida la vigencia temporal y se recargan los datos
        tabs.addChangeListener(e -> {
            if (!validarSesionVigente()) return;
            actualizarBannerPrueba();
            Component c = tabs.getSelectedComponent();
            if (c instanceof Recargable r) r.recargar();
        });

        setLayout(new BorderLayout());
        add(norte, BorderLayout.NORTH);
        add(tabs, BorderLayout.CENTER);

        actualizarBannerPrueba();
    }

    private boolean validarSesionVigente() {
        if (sesion.esSuperAdmin()) return true;
        try {
            String bloqueo = Seguridad.verificarVigenciaSesion(sesion);
            if (bloqueo != null) {
                Util.aviso(this, bloqueo);
                cerrarSesion();
                return false;
            }
        } catch (SQLException ex) {
            Util.error(this, ex);
        }
        return true;
    }

    private void actualizarBannerPrueba() {
        try {
            Seguridad.EstadoLicencia lic = Seguridad.obtenerLicencia();
            if (lic.esPrueba() && lic.estaVencida()) {
                lblBannerPrueba.setText("ATENCIÓN: El periodo de prueba del sistema venció el "
                        + Seguridad.FMT_FECHA_HORA.format(lic.fechaFin())
                        + ". Solo el Super Administrador puede ingresar.");
                lblBannerPrueba.setBackground(new Color(254, 226, 226));
                lblBannerPrueba.setForeground(new Color(153, 27, 27));
                lblBannerPrueba.setVisible(true);
            } else if (lic.esPrueba() && lic.fechaFin() != null) {
                String extra = sesion.esTemporal()
                        ? " | Tu permiso temporal vence el " + Seguridad.FMT_FECHA_HORA.format(sesion.expiraEn())
                        : "";
                lblBannerPrueba.setText("Periodo de prueba del sistema activo — vence el "
                        + Seguridad.FMT_FECHA_HORA.format(lic.fechaFin())
                        + " (" + lic.textoRestante() + " restantes)" + extra);
                lblBannerPrueba.setBackground(new Color(254, 243, 199));
                lblBannerPrueba.setForeground(new Color(146, 64, 14));
                lblBannerPrueba.setVisible(true);
            } else if (sesion.esTemporal()) {
                lblBannerPrueba.setText("Acceso en periodo de prueba temporal — tu permiso vence el "
                        + Seguridad.FMT_FECHA_HORA.format(sesion.expiraEn())
                        + " (" + Seguridad.formatearRestante(lic.ahoraServidor(), sesion.expiraEn()) + " restantes)");
                lblBannerPrueba.setBackground(new Color(254, 243, 199));
                lblBannerPrueba.setForeground(new Color(146, 64, 14));
                lblBannerPrueba.setVisible(true);
            } else {
                lblBannerPrueba.setVisible(false);
            }
        } catch (SQLException ignorada) {
            lblBannerPrueba.setVisible(false);
        }
    }

    private void cerrarSesion() {
        dispose();
        SwingUtilities.invokeLater(() -> new FrmLogin().setVisible(true));
    }

    private void mostrarCambioClave() {
        JPasswordField txtActual = new JPasswordField(16);
        JPasswordField txtNueva = new JPasswordField(16);
        JPasswordField txtConfirmar = new JPasswordField(16);

        JPanel panel = new JPanel(new GridLayout(3, 2, 8, 8));
        panel.add(new JLabel("Contraseña actual:"));
        panel.add(txtActual);
        panel.add(new JLabel("Nueva contraseña:"));
        panel.add(txtNueva);
        panel.add(new JLabel("Confirmar contraseña:"));
        panel.add(txtConfirmar);

        int opcion = JOptionPane.showConfirmDialog(this, panel, "Cambiar contraseña",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (opcion != JOptionPane.OK_OPTION) return;

        char[] actual = txtActual.getPassword();
        char[] nueva = txtNueva.getPassword();
        char[] confirmar = txtConfirmar.getPassword();
        try {
            if (nueva.length < Seguridad.MIN_LONGITUD_CLAVE) {
                Util.aviso(this, "La nueva contraseña debe tener al menos " + Seguridad.MIN_LONGITUD_CLAVE + " caracteres.");
                return;
            }
            if (!Arrays.equals(nueva, confirmar)) {
                Util.aviso(this, "La confirmación de la nueva contraseña no coincide.");
                return;
            }
            if (Seguridad.cambiarClavePropia(sesion.id(), actual, nueva)) {
                Util.aviso(this, "Contraseña actualizada correctamente.");
            } else {
                Util.aviso(this, "La contraseña actual es incorrecta.");
            }
        } catch (SQLException ex) {
            Util.error(this, ex);
        } finally {
            Arrays.fill(actual, '\0');
            Arrays.fill(nueva, '\0');
            Arrays.fill(confirmar, '\0');
        }
    }
}
