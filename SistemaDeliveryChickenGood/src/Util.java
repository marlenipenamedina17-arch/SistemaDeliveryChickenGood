import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.Component;
import java.sql.*;

/** Utilidades compartidas por todas las pantallas. */
public class Util {

    /** Elemento para los combos: guarda el id, el texto y (si aplica) el precio. */
    public static class Item {
        public final int id;
        public final String texto;
        public final double precio;

        public Item(int id, String texto, double precio) {
            this.id = id;
            this.texto = texto;
            this.precio = precio;
        }

        @Override
        public String toString() {
            return texto;
        }
    }

    public static DefaultTableModel modeloNoEditable(String... columnas) {
        return new DefaultTableModel(columnas, 0) {
            @Override
            public boolean isCellEditable(int fila, int col) {
                return false;
            }
        };
    }

    /** Ejecuta un SELECT y llena el modelo de la tabla. */
    public static void cargar(DefaultTableModel modelo, String sql, Object... params) throws SQLException {
        try (Connection cn = ConexionBD.getConexion();
             PreparedStatement ps = cn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                int n = rs.getMetaData().getColumnCount();
                modelo.setRowCount(0);
                while (rs.next()) {
                    Object[] fila = new Object[n];
                    for (int i = 0; i < n; i++) fila[i] = rs.getObject(i + 1);
                    modelo.addRow(fila);
                }
            }
        }
    }

    /** Llena un combo con un SELECT que devuelve (id, texto, precio). */
    public static void cargarItems(JComboBox<Item> combo, String sql) throws SQLException {
        try (Connection cn = ConexionBD.getConexion();
             Statement st = cn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            combo.removeAllItems();
            while (rs.next()) {
                combo.addItem(new Item(rs.getInt(1), rs.getString(2), rs.getDouble(3)));
            }
        }
    }

    public static void error(Component padre, Exception e) {
        JOptionPane.showMessageDialog(padre, e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
    }

    public static void aviso(Component padre, String mensaje) {
        JOptionPane.showMessageDialog(padre, mensaje, "Aviso", JOptionPane.INFORMATION_MESSAGE);
    }

    public static double redondear(double valor) {
        return Math.round(valor * 100.0) / 100.0;
    }
}
