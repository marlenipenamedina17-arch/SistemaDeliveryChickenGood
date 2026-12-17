import javax.swing.*;
import java.awt.*;
import java.sql.SQLException;
import java.util.Arrays;

/** Ventana de inicio de sesión del sistema. */
public class FrmLogin extends JFrame {

    private final JTextField txtUsuario = new JTextField(18);
    private final JPasswordField txtClave = new JPasswordField(18);

    public FrmLogin() {
        setTitle("Iniciar sesión - Chicken Good");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setResizable(false);

        JLabel titulo = new JLabel("Chicken Good - Acceso al Sistema", SwingConstants.CENTER);
        titulo.setFont(titulo.getFont().deriveFont(Font.BOLD, 17f));
        titulo.setForeground(Color.WHITE);
        titulo.setOpaque(true);
        titulo.setBackground(new Color(200, 80, 20));
        titulo.setPreferredSize(new Dimension(380, 48));

        JPanel form = new JPanel(new GridLayout(2, 2, 10, 10));
        form.setBorder(BorderFactory.createEmptyBorder(18, 22, 10, 22));
        form.add(new JLabel("Usuario:"));
        form.add(txtUsuario);
        form.add(new JLabel("Contraseña:"));
        form.add(txtClave);

        JButton btnIngresar = new JButton("Ingresar");
        JButton btnSalir = new JButton("Salir");
        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 12));
        botones.setBorder(BorderFactory.createEmptyBorder(0, 12, 6, 12));
        botones.add(btnSalir);
        botones.add(btnIngresar);

        btnIngresar.addActionListener(e -> ingresar());
        btnSalir.addActionListener(e -> System.exit(0));
        getRootPane().setDefaultButton(btnIngresar);

        setLayout(new BorderLayout());
        add(titulo, BorderLayout.NORTH);
        add(form, BorderLayout.CENTER);
        add(botones, BorderLayout.SOUTH);

        pack();
        setLocationRelativeTo(null);
    }

    private void ingresar() {
        String user = txtUsuario.getText().trim();
        char[] clave = txtClave.getPassword();
        try {
            if (user.isEmpty() || clave.length == 0) {
                Util.aviso(this, "Ingrese su usuario y contraseña.");
                return;
            }
            Seguridad.ResultadoLogin resultado = Seguridad.autenticar(user, clave);
            if (!resultado.ok()) {
                Util.aviso(this, resultado.mensajeError());
                txtClave.setText("");
                txtClave.requestFocus();
                return;
            }
            dispose();
            SwingUtilities.invokeLater(() -> new FrmPrincipal(resultado.usuario()).setVisible(true));
        } catch (SQLException ex) {
            Util.error(this, ex);
        } finally {
            Arrays.fill(clave, '\0');
        }
    }
}
