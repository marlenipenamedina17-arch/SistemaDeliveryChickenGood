import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.*;
import java.util.Arrays;

/** Gestión de usuarios, roles y permisos temporales (exclusiva para el Super Administrador). */
public class PanelUsuarios extends JPanel implements Recargable {

    private static final String VIG_PERMANENTE = "Permanente";
    private static final String VIG_MANTENER = "Mantener vencimiento actual";
    private static final String VIG_7 = "Prueba: 7 días";
    private static final String VIG_15 = "Prueba: 15 días";
    private static final String VIG_30 = "Prueba: 30 días";
    private static final String VIG_CUSTOM = "Prueba: personalizado (días)";

    private final Usuario sesion;
    private final JTextField txtNombre = new JTextField();
    private final JTextField txtUsuario = new JTextField();
    private final JPasswordField txtClave = new JPasswordField();
    private final JComboBox<String> cbRol = new JComboBox<>(new String[]{
            Usuario.ROL_SUPERADMIN, Usuario.ROL_ADMIN, Usuario.ROL_OPERADOR
    });
    private final JComboBox<String> cbVigencia = new JComboBox<>();
    private final JSpinner spDiasCustom = new JSpinner(new SpinnerNumberModel(7, 1, 365, 1));
    private final JCheckBox chkActivo = new JCheckBox("Usuario activo", true);
    private final DefaultTableModel modelo = Util.modeloNoEditable("ID", "Nombre", "Usuario", "Rol", "Estado", "Vigencia");
    private final JTable jtabla = new JTable(modelo);

    public PanelUsuarios(Usuario sesion) {
        this.sesion = sesion;

        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        cargarOpcionesVigencia(false);

        JPanel panelVigencia = new JPanel(new BorderLayout(6, 0));
        panelVigencia.add(cbVigencia, BorderLayout.CENTER);
        JPanel customBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        customBox.add(spDiasCustom);
        customBox.add(new JLabel("días"));
        panelVigencia.add(customBox, BorderLayout.EAST);
        spDiasCustom.setEnabled(false);

        JPanel form = new JPanel(new GridLayout(6, 2, 8, 8));
        form.add(new JLabel("Nombre completo:"));
        form.add(txtNombre);
        form.add(new JLabel("Usuario:"));
        form.add(txtUsuario);
        form.add(new JLabel("Contraseña (vacío = mantener al editar):"));
        form.add(txtClave);
        form.add(new JLabel("Rol:"));
        form.add(cbRol);
        form.add(new JLabel("Permiso / Vigencia:"));
        form.add(panelVigencia);
        form.add(new JLabel("Estado:"));
        form.add(chkActivo);

        JButton btnGuardar = new JButton("Guardar");
        JButton btnActualizar = new JButton("Actualizar");
        JButton btnEliminar = new JButton("Eliminar");
        JButton btnNuevo = new JButton("Nuevo");
        JPanel botones = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        botones.add(btnGuardar);
        botones.add(btnActualizar);
        botones.add(btnEliminar);
        botones.add(btnNuevo);

        JPanel norte = new JPanel(new BorderLayout(0, 10));
        norte.add(form, BorderLayout.NORTH);
        norte.add(botones, BorderLayout.SOUTH);
        add(norte, BorderLayout.NORTH);

        jtabla.setRowHeight(24);
        jtabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        add(new JScrollPane(jtabla), BorderLayout.CENTER);

        cbRol.addActionListener(e -> actualizarControlesVigencia());
        cbVigencia.addActionListener(e -> actualizarControlesVigencia());
        jtabla.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) seleccionar();
        });
        btnGuardar.addActionListener(e -> guardar());
        btnActualizar.addActionListener(e -> actualizar());
        btnEliminar.addActionListener(e -> eliminar());
        btnNuevo.addActionListener(e -> limpiar());

        cbRol.setSelectedItem(Usuario.ROL_OPERADOR);
        recargar();
    }

    private void cargarOpcionesVigencia(boolean incluirMantener) {
        cbVigencia.removeAllItems();
        if (incluirMantener) cbVigencia.addItem(VIG_MANTENER);
        cbVigencia.addItem(VIG_PERMANENTE);
        cbVigencia.addItem(VIG_7);
        cbVigencia.addItem(VIG_15);
        cbVigencia.addItem(VIG_30);
        cbVigencia.addItem(VIG_CUSTOM);
    }

    private void actualizarControlesVigencia() {
        boolean esSuper = Usuario.ROL_SUPERADMIN.equals(cbRol.getSelectedItem());
        if (esSuper) {
            cbVigencia.setSelectedItem(VIG_PERMANENTE);
            cbVigencia.setEnabled(false);
            spDiasCustom.setEnabled(false);
        } else {
            cbVigencia.setEnabled(true);
            spDiasCustom.setEnabled(VIG_CUSTOM.equals(cbVigencia.getSelectedItem()));
        }
    }

    /** Devuelve los días de prueba elegidos, 0 si es permanente, o -1 si se mantiene el vencimiento actual. */
    private int diasVigenciaSeleccionados() {
        if (Usuario.ROL_SUPERADMIN.equals(cbRol.getSelectedItem())) return 0;
        String sel = (String) cbVigencia.getSelectedItem();
        if (sel == null || VIG_PERMANENTE.equals(sel)) return 0;
        if (VIG_MANTENER.equals(sel)) return -1;
        if (VIG_7.equals(sel)) return 7;
        if (VIG_15.equals(sel)) return 15;
        if (VIG_30.equals(sel)) return 30;
        return (Integer) spDiasCustom.getValue();
    }

    @Override
    public void recargar() {
        try {
            Util.cargar(modelo,
                    "SELECT IdUsuario, Nombre, Usuario, Rol, "
                    + "CASE WHEN Activo = 1 THEN 'Activo' ELSE 'Inactivo' END, "
                    + "CASE WHEN ExpiraEn IS NULL THEN 'Permanente' "
                    + "     WHEN ExpiraEn <= GETDATE() THEN 'Vencido (' + CONVERT(VARCHAR(16), ExpiraEn, 120) + ')' "
                    + "     ELSE 'Prueba hasta ' + CONVERT(VARCHAR(16), ExpiraEn, 120) END "
                    + "FROM Usuarios ORDER BY IdUsuario");
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void seleccionar() {
        int fila = jtabla.getSelectedRow();
        if (fila < 0) return;
        txtNombre.setText(String.valueOf(modelo.getValueAt(fila, 1)));
        txtUsuario.setText(String.valueOf(modelo.getValueAt(fila, 2)));
        txtClave.setText("");
        String rol = String.valueOf(modelo.getValueAt(fila, 3));
        String vig = String.valueOf(modelo.getValueAt(fila, 5));
        boolean tieneVencimiento = !"Permanente".equals(vig);
        cargarOpcionesVigencia(tieneVencimiento);
        cbRol.setSelectedItem(rol);
        if (tieneVencimiento && !Usuario.ROL_SUPERADMIN.equals(rol)) {
            cbVigencia.setSelectedItem(VIG_MANTENER);
        } else {
            cbVigencia.setSelectedItem(VIG_PERMANENTE);
        }
        chkActivo.setSelected("Activo".equals(modelo.getValueAt(fila, 4)));
        actualizarControlesVigencia();
    }

    private int idSeleccionado() {
        int fila = jtabla.getSelectedRow();
        return fila < 0 ? -1 : ((Number) modelo.getValueAt(fila, 0)).intValue();
    }

    private void limpiar() {
        txtNombre.setText("");
        txtUsuario.setText("");
        txtClave.setText("");
        cargarOpcionesVigencia(false);
        cbRol.setSelectedItem(Usuario.ROL_OPERADOR);
        cbVigencia.setSelectedItem(VIG_PERMANENTE);
        spDiasCustom.setValue(7);
        chkActivo.setSelected(true);
        jtabla.clearSelection();
        actualizarControlesVigencia();
        txtNombre.requestFocus();
    }

    private boolean validarBasico(boolean requiereClave, char[] clave) {
        if (txtNombre.getText().trim().isEmpty()) {
            Util.aviso(this, "Complete el campo: Nombre completo.");
            txtNombre.requestFocus();
            return false;
        }
        String user = txtUsuario.getText().trim();
        if (user.isEmpty() || user.contains(" ")) {
            Util.aviso(this, "Ingrese un usuario válido (sin espacios).");
            txtUsuario.requestFocus();
            return false;
        }
        if (requiereClave && clave.length < Seguridad.MIN_LONGITUD_CLAVE) {
            Util.aviso(this, "La contraseña debe tener al menos " + Seguridad.MIN_LONGITUD_CLAVE + " caracteres.");
            txtClave.requestFocus();
            return false;
        }
        if (!requiereClave && clave.length > 0 && clave.length < Seguridad.MIN_LONGITUD_CLAVE) {
            Util.aviso(this, "La nueva contraseña debe tener al menos " + Seguridad.MIN_LONGITUD_CLAVE + " caracteres.");
            txtClave.requestFocus();
            return false;
        }
        return true;
    }

    private void guardar() {
        char[] clave = txtClave.getPassword();
        try {
            if (!validarBasico(true, clave)) return;
            int dias = diasVigenciaSeleccionados();
            String exprExpira = dias > 0 ? "DATEADD(DAY, ?, GETDATE())" : "NULL";
            String sql = "INSERT INTO Usuarios (Nombre, Usuario, ClaveHash, Rol, Activo, ExpiraEn) "
                    + "VALUES (?, ?, ?, ?, ?, " + exprExpira + ")";
            try (Connection cn = ConexionBD.getConexion();
                 PreparedStatement ps = cn.prepareStatement(sql)) {
                ps.setString(1, txtNombre.getText().trim());
                ps.setString(2, txtUsuario.getText().trim());
                ps.setString(3, Seguridad.hashClave(clave));
                ps.setString(4, (String) cbRol.getSelectedItem());
                ps.setBoolean(5, chkActivo.isSelected());
                if (dias > 0) ps.setInt(6, dias);
                ps.executeUpdate();
                limpiar();
                recargar();
            } catch (SQLException e) {
                manejarErrorSql(e);
            }
        } finally {
            Arrays.fill(clave, '\0');
        }
    }

    private void actualizar() {
        int id = idSeleccionado();
        if (id < 0) {
            Util.aviso(this, "Seleccione un usuario de la tabla.");
            return;
        }
        char[] clave = txtClave.getPassword();
        try {
            if (!validarBasico(false, clave)) return;

            String nuevoRol = (String) cbRol.getSelectedItem();
            boolean nuevoActivo = chkActivo.isSelected();

            if (id == sesion.id() && (!nuevoActivo || !Usuario.ROL_SUPERADMIN.equals(nuevoRol))) {
                Util.aviso(this, "No puede desactivar ni quitar el rol SUPERADMIN a su propia cuenta activa.");
                return;
            }

            try (Connection cn = ConexionBD.getConexion()) {
                if (esUltimoSuperAdminActivo(cn, id)
                        && (!nuevoActivo || !Usuario.ROL_SUPERADMIN.equals(nuevoRol))) {
                    Util.aviso(this, "Debe existir al menos un Super Administrador activo en el sistema.");
                    return;
                }

                boolean cambiarClave = clave.length > 0;
                int dias = diasVigenciaSeleccionados();

                StringBuilder sql = new StringBuilder("UPDATE Usuarios SET Nombre = ?, Usuario = ?, Rol = ?, Activo = ?");
                if (cambiarClave) sql.append(", ClaveHash = ?");
                if (dias == 0) sql.append(", ExpiraEn = NULL");
                else if (dias > 0) sql.append(", ExpiraEn = DATEADD(DAY, ?, GETDATE())");
                sql.append(" WHERE IdUsuario = ?");

                try (PreparedStatement ps = cn.prepareStatement(sql.toString())) {
                    int idx = 1;
                    ps.setString(idx++, txtNombre.getText().trim());
                    ps.setString(idx++, txtUsuario.getText().trim());
                    ps.setString(idx++, nuevoRol);
                    ps.setBoolean(idx++, nuevoActivo);
                    if (cambiarClave) ps.setString(idx++, Seguridad.hashClave(clave));
                    if (dias > 0) ps.setInt(idx++, dias);
                    ps.setInt(idx, id);
                    ps.executeUpdate();
                }
                limpiar();
                recargar();
            } catch (SQLException e) {
                manejarErrorSql(e);
            }
        } finally {
            Arrays.fill(clave, '\0');
        }
    }

    private void eliminar() {
        int id = idSeleccionado();
        if (id < 0) {
            Util.aviso(this, "Seleccione un usuario de la tabla.");
            return;
        }
        if (id == sesion.id()) {
            Util.aviso(this, "No puede eliminar su propia cuenta mientras tiene la sesión iniciada.");
            return;
        }
        if (JOptionPane.showConfirmDialog(this, "¿Eliminar el usuario seleccionado?", "Confirmar",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;

        try (Connection cn = ConexionBD.getConexion()) {
            if (esUltimoSuperAdminActivo(cn, id)) {
                Util.aviso(this, "No se puede eliminar al último Super Administrador activo.");
                return;
            }
            try (PreparedStatement ps = cn.prepareStatement("DELETE FROM Usuarios WHERE IdUsuario = ?")) {
                ps.setInt(1, id);
                ps.executeUpdate();
            }
            limpiar();
            recargar();
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private boolean esUltimoSuperAdminActivo(Connection cn, int idUsuario) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT Rol, Activo FROM Usuarios WHERE IdUsuario = ?")) {
            ps.setInt(1, idUsuario);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return false;
                boolean eraSuperActivo = Usuario.ROL_SUPERADMIN.equalsIgnoreCase(rs.getString("Rol"))
                        && rs.getBoolean("Activo");
                return eraSuperActivo && Seguridad.contarSuperAdminsActivos(cn) <= 1;
            }
        }
    }

    private void manejarErrorSql(SQLException e) {
        if (e.getErrorCode() == 2627 || e.getErrorCode() == 2601) {
            Util.aviso(this, "Ya existe un usuario con ese nombre de acceso.");
        } else {
            Util.error(this, e);
        }
    }
}
