import javax.swing.*;

public class Main {
    public static void main(String[] args) {
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    break;
                }
            }
        } catch (Exception ignorada) {
        }

        try {
            ConexionBD.getConexion().close();
            Seguridad.inicializar();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(null,
                    "No se pudo conectar o inicializar la base de datos:\n" + e.getMessage(),
                    "Error de conexión", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }

        SwingUtilities.invokeLater(() -> new FrmLogin().setVisible(true));
    }
}
