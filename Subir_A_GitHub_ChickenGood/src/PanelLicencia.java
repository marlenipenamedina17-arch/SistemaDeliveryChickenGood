import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.*;

/**
 * Panel exclusivo del Super Administrador para gestionar el periodo de prueba
 * global del sistema y los permisos temporales asignados a usuarios.
 */
public class PanelLicencia extends JPanel implements Recargable {

    private final Runnable onCambioLicencia;

    private final JLabel lblEstado = new JLabel("-");
    private final JLabel lblDetalle = new JLabel("-");
    private final JSpinner spDias = new JSpinner(new SpinnerNumberModel(15, 1, 365, 1));
    private final JTextField txtObs = new JTextField(24);

    private final DefaultTableModel modeloTemp = Util.modeloNoEditable(
            "ID", "Nombre", "Usuario", "Rol", "Vence", "Estado");
    private final JTable tablaTemp = new JTable(modeloTemp);

    public PanelLicencia(Runnable onCambioLicencia) {
        this.onCambioLicencia = onCambioLicencia;

        setLayout(new BorderLayout(10, 12));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        // --- Sección superior: Licencia / Periodo de prueba general del sistema ---
        JPanel secGlobal = new JPanel(new BorderLayout(8, 8));
        secGlobal.setBorder(BorderFactory.createTitledBorder("Periodo de prueba general del sistema"));

        JPanel estadoPanel = new JPanel(new GridLayout(2, 1, 4, 4));
        estadoPanel.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        lblEstado.setFont(lblEstado.getFont().deriveFont(Font.BOLD, 16f));
        estadoPanel.add(lblEstado);
        estadoPanel.add(lblDetalle);
        secGlobal.add(estadoPanel, BorderLayout.NORTH);

        JPanel filaConfig = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        filaConfig.add(new JLabel("Duración (días):"));
        filaConfig.add(spDias);
        filaConfig.add(new JLabel("Observación:"));
        filaConfig.add(txtObs);
        JButton btnAplicar = new JButton("Iniciar prueba");
        JButton btnExtender = new JButton("Extender (+días)");
        filaConfig.add(btnAplicar);
        filaConfig.add(btnExtender);

        JPanel filaRapida = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        JButton btn7 = new JButton("Prueba 7 días");
        JButton btn15 = new JButton("Prueba 15 días");
        JButton btn30 = new JButton("Prueba 30 días");
        JButton btnPerm = new JButton("Activar licencia permanente");
        filaRapida.add(btn7);
        filaRapida.add(btn15);
        filaRapida.add(btn30);
        filaRapida.add(btnPerm);

        JPanel controlesGlobal = new JPanel(new GridLayout(2, 1));
        controlesGlobal.add(filaConfig);
        controlesGlobal.add(filaRapida);
        secGlobal.add(controlesGlobal, BorderLayout.CENTER);

        add(secGlobal, BorderLayout.NORTH);

        // --- Sección inferior: Usuarios con permiso temporal ---
        JPanel secUsuarios = new JPanel(new BorderLayout(8, 8));
        secUsuarios.setBorder(BorderFactory.createTitledBorder("Usuarios con permiso temporal (periodo de prueba individual)"));

        tablaTemp.setRowHeight(24);
        tablaTemp.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        secUsuarios.add(new JScrollPane(tablaTemp), BorderLayout.CENTER);

        JPanel botUsuarios = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        JButton btnExt7 = new JButton("Extender +7 días");
        JButton btnExt15 = new JButton("Extender +15 días");
        JButton btnHacerPerm = new JButton("Quitar vencimiento (permanente)");
        JButton btnVencerAhora = new JButton("Finalizar prueba ahora");
        JButton btnActualizar = new JButton("Actualizar");
        botUsuarios.add(btnExt7);
        botUsuarios.add(btnExt15);
        botUsuarios.add(btnHacerPerm);
        botUsuarios.add(btnVencerAhora);
        botUsuarios.add(btnActualizar);
        secUsuarios.add(botUsuarios, BorderLayout.SOUTH);

        add(secUsuarios, BorderLayout.CENTER);

        // Acciones globales
        btnAplicar.addActionListener(e -> iniciarPrueba((Integer) spDias.getValue()));
        btnExtender.addActionListener(e -> extenderPrueba((Integer) spDias.getValue()));
        btn7.addActionListener(e -> iniciarPrueba(7));
        btn15.addActionListener(e -> iniciarPrueba(15));
        btn30.addActionListener(e -> iniciarPrueba(30));
        btnPerm.addActionListener(e -> activarPermanente());

        // Acciones sobre usuarios temporales
        btnExt7.addActionListener(e -> extenderUsuario(7));
        btnExt15.addActionListener(e -> extenderUsuario(15));
        btnHacerPerm.addActionListener(e -> hacerUsuarioPermanente());
        btnVencerAhora.addActionListener(e -> finalizarPruebaUsuario());
        btnActualizar.addActionListener(e -> recargar());

        recargar();
    }

    @Override
    public void recargar() {
        try {
            Seguridad.EstadoLicencia lic = Seguridad.obtenerLicencia();
            if (!lic.esPrueba()) {
                lblEstado.setText("Estado actual: LICENCIA PERMANENTE");
                lblEstado.setForeground(new Color(0, 128, 0));
                lblDetalle.setText("Sin fecha de vencimiento. Observación: "
                        + (lic.observacion() == null ? "-" : lic.observacion()));
            } else if (lic.estaVencida()) {
                lblEstado.setText("Estado actual: PERIODO DE PRUEBA VENCIDO");
                lblEstado.setForeground(new Color(185, 28, 28));
                lblDetalle.setText("Venció el " + Seguridad.FMT_FECHA_HORA.format(lic.fechaFin())
                        + " — Solo el Super Administrador puede ingresar. Obs.: "
                        + (lic.observacion() == null ? "-" : lic.observacion()));
            } else {
                lblEstado.setText("Estado actual: PERIODO DE PRUEBA ACTIVO (" + lic.textoRestante() + " restantes)");
                lblEstado.setForeground(new Color(180, 95, 0));
                lblDetalle.setText("Vence el " + Seguridad.FMT_FECHA_HORA.format(lic.fechaFin())
                        + " — Obs.: " + (lic.observacion() == null ? "-" : lic.observacion()));
            }

            if (lic.observacion() != null && txtObs.getText().isBlank()) {
                txtObs.setText(lic.observacion());
            }

            Util.cargar(modeloTemp,
                    "SELECT IdUsuario, Nombre, Usuario, Rol, "
                    + "CONVERT(VARCHAR(16), ExpiraEn, 120), "
                    + "CASE WHEN Activo = 0 THEN 'Inactivo' "
                    + "     WHEN ExpiraEn <= GETDATE() THEN 'Prueba vencida' "
                    + "     ELSE 'Vigente' END "
                    + "FROM Usuarios WHERE ExpiraEn IS NOT NULL ORDER BY ExpiraEn ASC");
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void iniciarPrueba(int dias) {
        if (JOptionPane.showConfirmDialog(this,
                "¿Activar un periodo de prueba general de " + dias + " días a partir de ahora?\n"
                + "Al vencer, solo el Super Administrador podrá ingresar.",
                "Confirmar periodo de prueba", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try {
            Seguridad.activarPruebaSistema(dias, txtObs.getText());
            recargar();
            notificarCambio();
            Util.aviso(this, "Periodo de prueba de " + dias + " días activado correctamente.");
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void extenderPrueba(int dias) {
        try {
            Seguridad.extenderPruebaSistema(dias);
            recargar();
            notificarCambio();
            Util.aviso(this, "Periodo de prueba extendido en " + dias + " días.");
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void activarPermanente() {
        if (JOptionPane.showConfirmDialog(this,
                "¿Cambiar el sistema a LICENCIA PERMANENTE (sin vencimiento global)?",
                "Confirmar licencia permanente", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try {
            Seguridad.activarLicenciaPermanente(txtObs.getText());
            recargar();
            notificarCambio();
            Util.aviso(this, "Licencia permanente activada.");
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private int idUsuarioSeleccionado() {
        int fila = tablaTemp.getSelectedRow();
        if (fila < 0) {
            Util.aviso(this, "Seleccione un usuario de la tabla.");
            return -1;
        }
        return ((Number) modeloTemp.getValueAt(fila, 0)).intValue();
    }

    private void extenderUsuario(int dias) {
        int id = idUsuarioSeleccionado();
        if (id < 0) return;
        try (Connection cn = ConexionBD.getConexion();
             PreparedStatement ps = cn.prepareStatement(
                     "UPDATE Usuarios SET Activo = 1, "
                     + "ExpiraEn = DATEADD(DAY, ?, CASE WHEN ExpiraEn IS NOT NULL AND ExpiraEn > GETDATE() THEN ExpiraEn ELSE GETDATE() END) "
                     + "WHERE IdUsuario = ? AND Rol <> 'SUPERADMIN'")) {
            ps.setInt(1, dias);
            ps.setInt(2, id);
            ps.executeUpdate();
            recargar();
            Util.aviso(this, "Permiso temporal extendido +" + dias + " días.");
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void hacerUsuarioPermanente() {
        int id = idUsuarioSeleccionado();
        if (id < 0) return;
        try (Connection cn = ConexionBD.getConexion();
             PreparedStatement ps = cn.prepareStatement(
                     "UPDATE Usuarios SET ExpiraEn = NULL WHERE IdUsuario = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
            recargar();
            Util.aviso(this, "El usuario ahora tiene acceso permanente.");
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void finalizarPruebaUsuario() {
        int id = idUsuarioSeleccionado();
        if (id < 0) return;
        if (JOptionPane.showConfirmDialog(this,
                "¿Finalizar inmediatamente el permiso temporal de este usuario?",
                "Confirmar", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try (Connection cn = ConexionBD.getConexion();
             PreparedStatement ps = cn.prepareStatement(
                     "UPDATE Usuarios SET ExpiraEn = DATEADD(MINUTE, -1, GETDATE()) "
                     + "WHERE IdUsuario = ? AND Rol <> 'SUPERADMIN'")) {
            ps.setInt(1, id);
            ps.executeUpdate();
            recargar();
            Util.aviso(this, "Permiso temporal finalizado.");
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void notificarCambio() {
        if (onCambioLicencia != null) onCambioLicencia.run();
    }
}
