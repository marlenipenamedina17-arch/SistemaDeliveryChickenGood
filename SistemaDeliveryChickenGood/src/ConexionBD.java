import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

public class ConexionBD {

    private static final String URL =
            "jdbc:sqlserver://localhost:1433;databaseName=BDDeliveryChickenGood;"
            + "encrypt=true;trustServerCertificate=true";

    public static Connection getConexion() throws SQLException {
        String user = System.getenv("DB_USER");
        String pass = System.getenv("DB_PASSWORD");
        if (user == null || pass == null) {
            throw new SQLException("Faltan las variables de entorno DB_USER y DB_PASSWORD");
        }
        return DriverManager.getConnection(URL, user, pass);
    }
}
