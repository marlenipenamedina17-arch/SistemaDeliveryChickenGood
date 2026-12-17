import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Base64;

/** Autenticación, hashing seguro (PBKDF2), gestión de Super Admin y permisos temporales / periodo de prueba. */
public class Seguridad {

    private static final String ALGORITMO = "PBKDF2WithHmacSHA256";
    private static final int ITERACIONES = 65536;
    private static final int LONGITUD_CLAVE = 256;
    private static final int LONGITUD_SALT = 16;

    public static final String USUARIO_SUPERADMIN = "superadmin";
    public static final String CLAVE_INICIAL_SUPERADMIN = "SuperAdmin123!";
    public static final int MIN_LONGITUD_CLAVE = 6;

    public static final String MODO_PERMANENTE = "PERMANENTE";
    public static final String MODO_PRUEBA = "PRUEBA";

    public static final DateTimeFormatter FMT_FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    public static final DateTimeFormatter FMT_ISO_MIN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final SecureRandom RANDOM = new SecureRandom();

    /** Resultado de un intento de inicio de sesión. */
    public record ResultadoLogin(Usuario usuario, String mensajeError) {
        public boolean ok() {
            return usuario != null;
        }
    }

    /** Estado global de licencia / periodo de prueba del sistema. */
    public record EstadoLicencia(
            String modo,
            LocalDateTime fechaInicio,
            LocalDateTime fechaFin,
            String observacion,
            LocalDateTime ahoraServidor
    ) {
        public boolean esPrueba() {
            return MODO_PRUEBA.equalsIgnoreCase(modo);
        }

        public boolean estaVencida() {
            return esPrueba() && fechaFin != null && ahoraServidor.isAfter(fechaFin);
        }

        public String textoRestante() {
            if (!esPrueba() || fechaFin == null) return "Sin vencimiento";
            return formatearRestante(ahoraServidor, fechaFin);
        }
    }

    /** Genera un hash PBKDF2-HMAC-SHA256 con salt aleatorio. */
    public static String hashClave(char[] clave) {
        byte[] salt = new byte[LONGITUD_SALT];
        RANDOM.nextBytes(salt);
        byte[] hash = derivar(clave, salt, ITERACIONES, LONGITUD_CLAVE);
        return "PBKDF2$" + ITERACIONES + "$"
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(hash);
    }

    public static String hashClave(String clave) {
        char[] chars = clave.toCharArray();
        try {
            return hashClave(chars);
        } finally {
            Arrays.fill(chars, '\0');
        }
    }

    /** Verifica una contraseña en texto plano contra el hash almacenado en BD. */
    public static boolean verificarClave(char[] clave, String hashGuardado) {
        if (clave == null || hashGuardado == null) return false;
        String[] partes = hashGuardado.split("\\$");
        if (partes.length != 4 || !"PBKDF2".equals(partes[0])) return false;
        try {
            int iter = Integer.parseInt(partes[1]);
            byte[] salt = Base64.getDecoder().decode(partes[2]);
            byte[] esperado = Base64.getDecoder().decode(partes[3]);
            byte[] calculado = derivar(clave, salt, iter, esperado.length * 8);
            return MessageDigest.isEqual(esperado, calculado);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] derivar(char[] clave, byte[] salt, int iteraciones, int bits) {
        PBEKeySpec spec = new PBEKeySpec(clave, salt, iteraciones, bits);
        try {
            SecretKeyFactory skf = SecretKeyFactory.getInstance(ALGORITMO);
            return skf.generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Error al procesar contraseña", e);
        } finally {
            spec.clearPassword();
        }
    }

    /** Devuelve la fecha/hora actual del servidor de base de datos. */
    public static LocalDateTime ahoraServidor(Connection cn) throws SQLException {
        try (Statement st = cn.createStatement();
             ResultSet rs = st.executeQuery("SELECT CURRENT_TIMESTAMP")) {
            rs.next();
            return rs.getTimestamp(1).toLocalDateTime();
        }
    }

    /**
     * Garantiza que existan las tablas necesarias y al menos un Super Administrador activo.
     * Soporta tanto SQL Server como H2 embebida para despliegue en la nube.
     */
    public static void inicializar() throws SQLException {
        try (Connection cn = ConexionBD.getConexion()) {
            if (ConexionBD.esH2()) {
                inicializarH2(cn);
            } else {
                inicializarSqlServer(cn);
            }
            asegurarSuperAdmin(cn);
        }
    }

    private static void inicializarSqlServer(Connection cn) throws SQLException {
        try (Statement st = cn.createStatement()) {
            st.execute("""
                    IF OBJECT_ID('dbo.Usuarios', 'U') IS NULL
                    BEGIN
                        CREATE TABLE dbo.Usuarios (
                            IdUsuario INT IDENTITY(1,1) PRIMARY KEY,
                            Nombre    VARCHAR(80)  NOT NULL,
                            Usuario   VARCHAR(40)  NOT NULL UNIQUE,
                            ClaveHash VARCHAR(200) NOT NULL,
                            Rol       VARCHAR(20)  NOT NULL DEFAULT 'OPERADOR'
                                      CHECK (Rol IN ('SUPERADMIN', 'ADMIN', 'OPERADOR')),
                            Activo    BIT          NOT NULL DEFAULT 1,
                            ExpiraEn  DATETIME     NULL,
                            CreadoEn  DATETIME     NOT NULL DEFAULT GETDATE()
                        );
                    END
                    """);

            st.execute("""
                    IF COL_LENGTH('dbo.Usuarios', 'ExpiraEn') IS NULL
                    BEGIN
                        ALTER TABLE dbo.Usuarios ADD ExpiraEn DATETIME NULL;
                    END
                    """);

            st.execute("""
                    IF OBJECT_ID('dbo.LicenciaSistema', 'U') IS NULL
                    BEGIN
                        CREATE TABLE dbo.LicenciaSistema (
                            IdLicencia  INT          PRIMARY KEY CHECK (IdLicencia = 1),
                            Modo        VARCHAR(20)  NOT NULL DEFAULT 'PERMANENTE'
                                        CHECK (Modo IN ('PERMANENTE', 'PRUEBA')),
                            FechaInicio DATETIME     NOT NULL DEFAULT GETDATE(),
                            FechaFin    DATETIME     NULL,
                            Observacion VARCHAR(150) NULL
                        );
                    END
                    """);

            st.execute("""
                    IF NOT EXISTS (SELECT 1 FROM dbo.LicenciaSistema WHERE IdLicencia = 1)
                    BEGIN
                        INSERT INTO dbo.LicenciaSistema (IdLicencia, Modo, FechaInicio, FechaFin, Observacion)
                        VALUES (1, 'PERMANENTE', GETDATE(), NULL, 'Licencia completa');
                    END
                    """);
        }
    }

    private static void inicializarH2(Connection cn) throws SQLException {
        try (Statement st = cn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS Productos (
                        IdProducto INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        Nombre     VARCHAR(80)   NOT NULL,
                        Categoria  VARCHAR(40)   NOT NULL,
                        Precio     DECIMAL(10,2) NOT NULL,
                        Stock      INT           NOT NULL DEFAULT 0
                    )
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS Clientes (
                        IdCliente INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        Nombre    VARCHAR(80)  NOT NULL,
                        Telefono  VARCHAR(15)  NOT NULL,
                        Direccion VARCHAR(150) NOT NULL
                    )
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS Repartidores (
                        IdRepartidor INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        Nombre       VARCHAR(80) NOT NULL,
                        Telefono     VARCHAR(15) NOT NULL,
                        Estado       VARCHAR(15) NOT NULL DEFAULT 'Disponible'
                    )
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS Pedidos (
                        IdPedido     INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        Fecha        TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        IdCliente    INT           NOT NULL REFERENCES Clientes(IdCliente),
                        IdRepartidor INT           NULL REFERENCES Repartidores(IdRepartidor),
                        Total        DECIMAL(10,2) NOT NULL,
                        Estado       VARCHAR(20)   NOT NULL DEFAULT 'Pendiente'
                    )
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS DetallePedido (
                        IdDetalle  INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        IdPedido   INT           NOT NULL REFERENCES Pedidos(IdPedido),
                        IdProducto INT           NOT NULL REFERENCES Productos(IdProducto),
                        Cantidad   INT           NOT NULL,
                        Precio     DECIMAL(10,2) NOT NULL,
                        Subtotal   DECIMAL(10,2) NOT NULL
                    )
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS Usuarios (
                        IdUsuario INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
                        Nombre    VARCHAR(80)  NOT NULL,
                        Usuario   VARCHAR(40)  NOT NULL UNIQUE,
                        ClaveHash VARCHAR(200) NOT NULL,
                        Rol       VARCHAR(20)  NOT NULL DEFAULT 'OPERADOR'
                                  CHECK (Rol IN ('SUPERADMIN', 'ADMIN', 'OPERADOR')),
                        Activo    BOOLEAN      NOT NULL DEFAULT TRUE,
                        ExpiraEn  TIMESTAMP    NULL,
                        CreadoEn  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
                    )
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS LicenciaSistema (
                        IdLicencia  INT          PRIMARY KEY CHECK (IdLicencia = 1),
                        Modo        VARCHAR(20)  NOT NULL DEFAULT 'PERMANENTE'
                                    CHECK (Modo IN ('PERMANENTE', 'PRUEBA')),
                        FechaInicio TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        FechaFin    TIMESTAMP    NULL,
                        Observacion VARCHAR(150) NULL
                    )
                    """);

            if (contarTabla(st, "Productos") == 0) {
                st.execute("""
                        INSERT INTO Productos (Nombre, Categoria, Precio, Stock) VALUES
                        ('Pollo a la brasa 1/4',  'Pollos',  14.00, 50),
                        ('Pollo a la brasa 1/2',  'Pollos',  27.00, 40),
                        ('Pollo a la brasa entero','Pollos', 52.00, 30),
                        ('Salchipapa',            'Extras',  10.00, 40),
                        ('Chaufa de pollo',       'Platos',  12.00, 30),
                        ('Ensalada familiar',     'Extras',   8.00, 25),
                        ('Gaseosa 1.5 L',         'Bebidas',  8.00, 60),
                        ('Chicha morada 1 L',     'Bebidas',  7.00, 30)
                        """);
            }
            if (contarTabla(st, "Clientes") == 0) {
                st.execute("""
                        INSERT INTO Clientes (Nombre, Telefono, Direccion) VALUES
                        ('Juan Pérez',  '987654321', 'Jr. Lima 123, Nueva Cajamarca'),
                        ('María López', '912345678', 'Av. Marginal 456, Nueva Cajamarca')
                        """);
            }
            if (contarTabla(st, "Repartidores") == 0) {
                st.execute("""
                        INSERT INTO Repartidores (Nombre, Telefono) VALUES
                        ('Carlos Ramírez', '955111222'),
                        ('Luis Torres',    '955333444')
                        """);
            }
            if (contarTabla(st, "LicenciaSistema") == 0) {
                st.execute("""
                        INSERT INTO LicenciaSistema (IdLicencia, Modo, FechaInicio, FechaFin, Observacion)
                        VALUES (1, 'PERMANENTE', CURRENT_TIMESTAMP, NULL, 'Licencia completa')
                        """);
            }
        }
    }

    private static int contarTabla(Statement st, String tabla) throws SQLException {
        try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + tabla)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static void asegurarSuperAdmin(Connection cn) throws SQLException {
        int superAdmins = contarSuperAdminsActivos(cn);
        if (superAdmins > 0) return;

        try (PreparedStatement check = cn.prepareStatement(
                "SELECT IdUsuario FROM Usuarios WHERE Usuario = ?")) {
            check.setString(1, USUARIO_SUPERADMIN);
            try (ResultSet rs = check.executeQuery()) {
                if (rs.next()) {
                    try (PreparedStatement upd = cn.prepareStatement(
                            "UPDATE Usuarios SET Rol = ?, Activo = ?, ExpiraEn = NULL WHERE IdUsuario = ?")) {
                        upd.setString(1, Usuario.ROL_SUPERADMIN);
                        upd.setBoolean(2, true);
                        upd.setInt(3, rs.getInt(1));
                        upd.executeUpdate();
                    }
                } else {
                    try (PreparedStatement ins = cn.prepareStatement(
                            "INSERT INTO Usuarios (Nombre, Usuario, ClaveHash, Rol, Activo, ExpiraEn) VALUES (?, ?, ?, ?, ?, NULL)")) {
                        ins.setString(1, "Super Administrador");
                        ins.setString(2, USUARIO_SUPERADMIN);
                        ins.setString(3, hashClave(CLAVE_INICIAL_SUPERADMIN));
                        ins.setString(4, Usuario.ROL_SUPERADMIN);
                        ins.setBoolean(5, true);
                        ins.executeUpdate();
                    }
                }
            }
        }
    }

    /** Autentica credenciales verificando cuenta activa, licencia global y permiso temporal del usuario. */
    public static ResultadoLogin autenticar(String usuario, char[] clave) throws SQLException {
        try (Connection cn = ConexionBD.getConexion();
             PreparedStatement ps = cn.prepareStatement(
                     "SELECT IdUsuario, Nombre, Usuario, ClaveHash, Rol, Activo, ExpiraEn, CURRENT_TIMESTAMP AS Ahora "
                     + "FROM Usuarios WHERE Usuario = ?")) {
            ps.setString(1, usuario.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return new ResultadoLogin(null, "Usuario o contraseña incorrectos.");
                }
                String hash = rs.getString("ClaveHash");
                if (!verificarClave(clave, hash)) {
                    return new ResultadoLogin(null, "Usuario o contraseña incorrectos.");
                }
                boolean activo = rs.getBoolean("Activo");
                if (!activo) {
                    return new ResultadoLogin(null, "Esta cuenta está inactiva. Contacte al Super Administrador.");
                }

                String rol = rs.getString("Rol");
                Timestamp tsExp = rs.getTimestamp("ExpiraEn");
                LocalDateTime expiraEn = tsExp == null ? null : tsExp.toLocalDateTime();
                LocalDateTime ahora = rs.getTimestamp("Ahora").toLocalDateTime();

                Usuario u = new Usuario(
                        rs.getInt("IdUsuario"),
                        rs.getString("Nombre"),
                        rs.getString("Usuario"),
                        rol,
                        true,
                        expiraEn
                );

                if (!u.esSuperAdmin()) {
                    String bloqueo = verificarVigenciaAcceso(cn, u, ahora);
                    if (bloqueo != null) {
                        return new ResultadoLogin(null, bloqueo);
                    }
                }
                return new ResultadoLogin(u, null);
            }
        }
    }

    /** Verifica si la sesión de un usuario no-superadmin sigue vigente (licencia global + permiso individual). */
    public static String verificarVigenciaSesion(Usuario u) throws SQLException {
        if (u.esSuperAdmin()) return null;
        try (Connection cn = ConexionBD.getConexion();
             PreparedStatement ps = cn.prepareStatement(
                     "SELECT Activo, ExpiraEn, CURRENT_TIMESTAMP AS Ahora FROM Usuarios WHERE IdUsuario = ?")) {
            ps.setInt(1, u.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || !rs.getBoolean("Activo")) {
                    return "Su cuenta fue desactivada por el Super Administrador.";
                }
                Timestamp tsExp = rs.getTimestamp("ExpiraEn");
                LocalDateTime expira = tsExp == null ? null : tsExp.toLocalDateTime();
                LocalDateTime ahora = rs.getTimestamp("Ahora").toLocalDateTime();
                Usuario actualizado = new Usuario(u.id(), u.nombre(), u.usuario(), u.rol(), true, expira);
                return verificarVigenciaAcceso(cn, actualizado, ahora);
            }
        }
    }

    private static String verificarVigenciaAcceso(Connection cn, Usuario u, LocalDateTime ahora) throws SQLException {
        EstadoLicencia lic = obtenerLicencia(cn);
        if (lic.estaVencida()) {
            return "El periodo de prueba del sistema venció el " + FMT_FECHA_HORA.format(lic.fechaFin())
                    + ".\nContacte al Super Administrador para renovar el acceso.";
        }
        if (u.expiraEn() != null && ahora.isAfter(u.expiraEn())) {
            return "Su permiso temporal venció el " + FMT_FECHA_HORA.format(u.expiraEn())
                    + ".\nContacte al Super Administrador para extender su periodo de prueba.";
        }
        return null;
    }

    /** Lee el estado actual de la licencia / periodo de prueba del sistema. */
    public static EstadoLicencia obtenerLicencia() throws SQLException {
        try (Connection cn = ConexionBD.getConexion()) {
            return obtenerLicencia(cn);
        }
    }

    private static EstadoLicencia obtenerLicencia(Connection cn) throws SQLException {
        try (Statement st = cn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT Modo, FechaInicio, FechaFin, Observacion, CURRENT_TIMESTAMP AS Ahora "
                     + "FROM LicenciaSistema WHERE IdLicencia = 1")) {
            if (!rs.next()) {
                LocalDateTime ahora = LocalDateTime.now();
                return new EstadoLicencia(MODO_PERMANENTE, ahora, null, "Licencia completa", ahora);
            }
            Timestamp tsIni = rs.getTimestamp("FechaInicio");
            Timestamp tsFin = rs.getTimestamp("FechaFin");
            Timestamp tsAhora = rs.getTimestamp("Ahora");
            return new EstadoLicencia(
                    rs.getString("Modo"),
                    tsIni == null ? null : tsIni.toLocalDateTime(),
                    tsFin == null ? null : tsFin.toLocalDateTime(),
                    rs.getString("Observacion"),
                    tsAhora.toLocalDateTime()
            );
        }
    }

    /** Configura un periodo de prueba global del sistema por N días a partir de la hora del servidor. */
    public static void activarPruebaSistema(int dias, String observacion) throws SQLException {
        try (Connection cn = ConexionBD.getConexion()) {
            LocalDateTime ahora = ahoraServidor(cn);
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE LicenciaSistema SET Modo = ?, FechaInicio = ?, FechaFin = ?, Observacion = ? WHERE IdLicencia = 1")) {
                ps.setString(1, MODO_PRUEBA);
                ps.setTimestamp(2, Timestamp.valueOf(ahora));
                ps.setTimestamp(3, Timestamp.valueOf(ahora.plusDays(dias)));
                ps.setString(4, observacion == null || observacion.isBlank()
                        ? "Periodo de prueba de " + dias + " días"
                        : observacion.trim());
                ps.executeUpdate();
            }
        }
    }

    /** Extiende la prueba global sumando N días desde la fecha fin actual (si sigue vigente) o desde hoy. */
    public static void extenderPruebaSistema(int dias) throws SQLException {
        try (Connection cn = ConexionBD.getConexion()) {
            EstadoLicencia lic = obtenerLicencia(cn);
            LocalDateTime base = (lic.fechaFin() != null && lic.fechaFin().isAfter(lic.ahoraServidor()))
                    ? lic.fechaFin()
                    : lic.ahoraServidor();
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE LicenciaSistema SET Modo = ?, FechaFin = ? WHERE IdLicencia = 1")) {
                ps.setString(1, MODO_PRUEBA);
                ps.setTimestamp(2, Timestamp.valueOf(base.plusDays(dias)));
                ps.executeUpdate();
            }
        }
    }

    /** Activa la licencia permanente del sistema (sin fecha de vencimiento). */
    public static void activarLicenciaPermanente(String observacion) throws SQLException {
        try (Connection cn = ConexionBD.getConexion()) {
            LocalDateTime ahora = ahoraServidor(cn);
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE LicenciaSistema SET Modo = ?, FechaInicio = ?, FechaFin = NULL, Observacion = ? "
                    + "WHERE IdLicencia = 1")) {
                ps.setString(1, MODO_PERMANENTE);
                ps.setTimestamp(2, Timestamp.valueOf(ahora));
                ps.setString(3, observacion == null || observacion.isBlank() ? "Licencia completa" : observacion.trim());
                ps.executeUpdate();
            }
        }
    }

    /** Cambia la contraseña del usuario autenticado tras verificar su contraseña actual. */
    public static boolean cambiarClavePropia(int idUsuario, char[] claveActual, char[] claveNueva) throws SQLException {
        try (Connection cn = ConexionBD.getConexion()) {
            String hashActual;
            try (PreparedStatement ps = cn.prepareStatement("SELECT ClaveHash FROM Usuarios WHERE IdUsuario = ?")) {
                ps.setInt(1, idUsuario);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return false;
                    hashActual = rs.getString(1);
                }
            }
            if (!verificarClave(claveActual, hashActual)) return false;

            try (PreparedStatement upd = cn.prepareStatement("UPDATE Usuarios SET ClaveHash = ? WHERE IdUsuario = ?")) {
                upd.setString(1, hashClave(claveNueva));
                upd.setInt(2, idUsuario);
                upd.executeUpdate();
                return true;
            }
        }
    }

    public static int contarSuperAdminsActivos(Connection cn) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT COUNT(*) FROM Usuarios WHERE Rol = 'SUPERADMIN' AND Activo = ?")) {
            ps.setBoolean(1, true);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public static String formatearRestante(LocalDateTime desde, LocalDateTime hasta) {
        if (hasta == null) return "Permanente";
        Duration d = Duration.between(desde, hasta);
        if (d.isNegative() || d.isZero()) return "Vencido";
        long dias = d.toDays();
        long horas = d.toHours() % 24;
        if (dias > 0) {
            return dias + (dias == 1 ? " día" : " días") + (horas > 0 ? " y " + horas + " h" : "");
        }
        long mins = d.toMinutes() % 60;
        if (horas > 0) {
            return horas + " h y " + mins + " min";
        }
        return Math.max(1, mins) + " min";
    }
}
