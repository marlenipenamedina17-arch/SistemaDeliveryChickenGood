import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.sql.*;
import java.util.Collections;

/**
 * Pantalla genérica de mantenimiento (Guardar, Actualizar, Eliminar, Nuevo).
 * Se usa para Productos, Clientes y Repartidores.
 * tipos: 'T' = texto, 'D' = decimal, 'I' = entero.
 */
public class PanelCrud extends JPanel implements Recargable {

    private final String tabla, idCol;
    private final String[] etiquetas, columnas;
    private final char[] tipos;
    private final JTextField[] campos;
    private final DefaultTableModel modelo;
    private final JTable jtabla;

    public PanelCrud(String tabla, String idCol, String[] etiquetas, String[] columnas, char[] tipos) {
        this.tabla = tabla;
        this.idCol = idCol;
        this.etiquetas = etiquetas;
        this.columnas = columnas;
        this.tipos = tipos;

        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel form = new JPanel(new GridLayout(etiquetas.length, 2, 8, 8));
        campos = new JTextField[etiquetas.length];
        for (int i = 0; i < etiquetas.length; i++) {
            form.add(new JLabel(etiquetas[i]));
            campos[i] = new JTextField();
            form.add(campos[i]);
        }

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

        String[] cabecera = new String[etiquetas.length + 1];
        cabecera[0] = "ID";
        System.arraycopy(etiquetas, 0, cabecera, 1, etiquetas.length);
        modelo = Util.modeloNoEditable(cabecera);
        jtabla = new JTable(modelo);
        jtabla.setRowHeight(24);
        jtabla.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        add(new JScrollPane(jtabla), BorderLayout.CENTER);

        jtabla.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) seleccionar();
        });
        btnGuardar.addActionListener(e -> guardar());
        btnActualizar.addActionListener(e -> actualizar());
        btnEliminar.addActionListener(e -> eliminar());
        btnNuevo.addActionListener(e -> limpiar());

        recargar();
    }

    @Override
    public void recargar() {
        try {
            Util.cargar(modelo, "SELECT " + idCol + ", " + String.join(", ", columnas)
                    + " FROM " + tabla + " ORDER BY " + idCol);
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void seleccionar() {
        int fila = jtabla.getSelectedRow();
        if (fila < 0) return;
        for (int i = 0; i < campos.length; i++) {
            campos[i].setText(String.valueOf(modelo.getValueAt(fila, i + 1)));
        }
    }

    private int idSeleccionado() {
        int fila = jtabla.getSelectedRow();
        return fila < 0 ? -1 : ((Number) modelo.getValueAt(fila, 0)).intValue();
    }

    private void limpiar() {
        for (JTextField c : campos) c.setText("");
        jtabla.clearSelection();
        campos[0].requestFocus();
    }

    private boolean validar() {
        for (int i = 0; i < campos.length; i++) {
            String t = campos[i].getText().trim();
            if (t.isEmpty()) {
                Util.aviso(this, "Complete el campo: " + etiquetas[i]);
                campos[i].requestFocus();
                return false;
            }
            try {
                if (tipos[i] == 'D' && new BigDecimal(t).signum() < 0) throw new NumberFormatException();
                if (tipos[i] == 'I' && Integer.parseInt(t) < 0) throw new NumberFormatException();
            } catch (NumberFormatException ex) {
                Util.aviso(this, "Valor no válido en: " + etiquetas[i]);
                campos[i].requestFocus();
                return false;
            }
        }
        return true;
    }

    private void guardar() {
        if (!validar()) return;
        String sql = "INSERT INTO " + tabla + " (" + String.join(", ", columnas) + ") VALUES ("
                + String.join(", ", Collections.nCopies(columnas.length, "?")) + ")";
        ejecutar(sql, -1);
    }

    private void actualizar() {
        int id = idSeleccionado();
        if (id < 0) {
            Util.aviso(this, "Seleccione un registro de la tabla.");
            return;
        }
        if (!validar()) return;
        StringBuilder set = new StringBuilder();
        for (int i = 0; i < columnas.length; i++) {
            if (i > 0) set.append(", ");
            set.append(columnas[i]).append(" = ?");
        }
        ejecutar("UPDATE " + tabla + " SET " + set + " WHERE " + idCol + " = ?", id);
    }

    private void ejecutar(String sql, int id) {
        try (Connection cn = ConexionBD.getConexion();
             PreparedStatement ps = cn.prepareStatement(sql)) {
            for (int i = 0; i < campos.length; i++) ps.setString(i + 1, campos[i].getText().trim());
            if (id >= 0) ps.setInt(campos.length + 1, id);
            ps.executeUpdate();
            limpiar();
            recargar();
        } catch (SQLException e) {
            Util.error(this, e);
        }
    }

    private void eliminar() {
        int id = idSeleccionado();
        if (id < 0) {
            Util.aviso(this, "Seleccione un registro de la tabla.");
            return;
        }
        if (JOptionPane.showConfirmDialog(this, "¿Eliminar el registro seleccionado?", "Confirmar",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try (Connection cn = ConexionBD.getConexion();
             PreparedStatement ps = cn.prepareStatement("DELETE FROM " + tabla + " WHERE " + idCol + " = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
            limpiar();
            recargar();
        } catch (SQLException e) {
            if (e.getErrorCode() == 547) {
                Util.aviso(this, "No se puede eliminar: el registro tiene pedidos asociados.");
            } else {
                Util.error(this, e);
            }
        }
    }
}
