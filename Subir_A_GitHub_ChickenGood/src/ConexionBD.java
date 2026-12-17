import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;

/** Conexión dual: SQL Server (local/producción) o H2 embebida (despliegue rápido en la nube). */
public class ConexionBD {

    private static final String URL_DEFECTO =
            "jdbc:sqlserver://localhost:1433;databaseName=BDDeliveryChickenGood;"
            + "encrypt=true;trustServerCertificate=true";

    private static Map<String, String> envArchivo;

    public static boolean esH2() {
        String modo = obtenerConfig("DB_MODE", "");
        if ("h2".equalsIgnoreCase(modo)) return true;
        String url = obtenerConfig("DB_URL", "");
        return url.toLowerCase().startsWith("jdbc:h2:");
    }

    public static Connection getConexion() throws SQLException {
        if (esH2()) {
            String ruta = obtenerConfig("H2_PATH", "./data/chickengood");
            String urlH2 = obtenerConfig("DB_URL", "");
            if (!urlH2.toLowerCase().startsWith("jdbc:h2:")) {
                urlH2 = "jdbc:h2:file:" + ruta + ";MODE=MSSQLServer;DATABASE_TO_UPPER=FALSE";
            }
            return DriverManager.getConnection(urlH2, "sa", "");
        }
        String url = obtenerConfig("DB_URL", URL_DEFECTO);
        String user = obtenerConfig("DB_USER", null);
        String pass = obtenerConfig("DB_PASSWORD", null);
        if (user == null || pass == null) {
            throw new SQLException("Faltan DB_USER y DB_PASSWORD (como variables de entorno o en el archivo .env)");
        }
        return DriverManager.getConnection(url, user, pass);
    }

    public static String obtenerConfig(String clave, String defecto) {
        String val = System.getenv(clave);
        if (val != null && !val.isBlank()) return val.trim();
        Map<String, String> mapa = cargarEnvArchivo();
        String desdeArchivo = mapa.get(clave);
        if (desdeArchivo != null && !desdeArchivo.isBlank()) return desdeArchivo;
        return defecto;
    }

    private static synchronized Map<String, String> cargarEnvArchivo() {
        if (envArchivo != null) return envArchivo;
        envArchivo = new HashMap<>();
        Path[] candidatos = { Path.of(".env"), Path.of("SistemaDeliveryChickenGood", ".env") };
        for (Path p : candidatos) {
            if (Files.isRegularFile(p)) {
                try {
                    for (String linea : Files.readAllLines(p)) {
                        String l = linea.trim();
                        if (l.isEmpty() || l.startsWith("#")) continue;
                        int eq = l.indexOf('=');
                        if (eq > 0) {
                            envArchivo.put(l.substring(0, eq).trim(), l.substring(eq + 1).trim());
                        }
                    }
                    break;
                } catch (IOException ignorada) {
                }
            }
        }
        return envArchivo;
    }
}
