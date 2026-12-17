import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.*;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * Servidor Web integrado (HTTP + REST API) para acceder al Sistema Delivery Chicken Good
 * desde el navegador (PC, celular, red local o despliegue 24/7 en la nube).
 */
public class ServidorWeb {

    private static final String COOKIE_SESION = "CG_SESSION";
    private static final String RUTA_CREADORA = "/marleny-pena";
    private static final String CREADORA = "Marleny Jovany Peña Medina";
    private static final long TIMEOUT_SESION_SEG = 8 * 3600;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<String, SesionWeb> SESIONES = new ConcurrentHashMap<>();

    private record SesionWeb(Usuario usuario, Instant expiraSesion) {}

    public static void main(String[] args) throws Exception {
        final int puerto = args.length > 0
                ? Integer.parseInt(args[0])
                : Integer.parseInt(ConexionBD.obtenerConfig("PORT", "8080"));

        // Verificar conexión y asegurar tablas Usuarios / LicenciaSistema / superadmin
        ConexionBD.getConexion().close();
        Seguridad.inicializar();

        HttpServer server = HttpServer.create(new InetSocketAddress("0.0.0.0", puerto), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/api/", ex -> manejarApi(ex, puerto));
        server.createContext("/", ServidorWeb::manejarEstatico);
        server.start();

        System.out.println("============================================================");
        System.out.println(" Chicken Good - Sistema Delivery WEB activo");
        System.out.println(" Motor BD:  " + (ConexionBD.esH2() ? "H2 Embebida (Nube/Portable)" : "SQL Server"));
        System.out.println(" Creadora:  " + CREADORA);
        System.out.println(" Local:     http://localhost:" + puerto + RUTA_CREADORA);
        for (String ip : obtenerIpsLocales()) {
            System.out.println(" Red Wi-Fi: http://" + ip + ":" + puerto + RUTA_CREADORA);
        }
        System.out.println("============================================================");
    }

    // ------------------- Archivos estáticos -------------------

    private static void manejarEstatico(HttpExchange ex) throws IOException {
        try {
            String reqPath = ex.getRequestURI().getPath();
            if ("/health".equals(reqPath)) {
                enviarJson(ex, 200, Map.of("ok", true));
                return;
            }
            if (!"GET".equalsIgnoreCase(ex.getRequestMethod()) && !"HEAD".equalsIgnoreCase(ex.getRequestMethod())) {
                enviarJson(ex, 405, Map.of("error", "Método no permitido"));
                return;
            }
            if ("/".equals(reqPath)) {
                ex.getResponseHeaders().set("Location", RUTA_CREADORA);
                ex.sendResponseHeaders(302, -1);
                ex.close();
                return;
            }
            if (RUTA_CREADORA.equalsIgnoreCase(reqPath)
                    || (RUTA_CREADORA + "/").equalsIgnoreCase(reqPath)
                    || "/marleny".equalsIgnoreCase(reqPath)
                    || "/pena".equalsIgnoreCase(reqPath)
                    || "/index.html".equalsIgnoreCase(reqPath)) {
                Path archivo = resolverArchivoWeb("index.html");
                if (archivo == null) {
                    enviarTexto(ex, 404, "text/plain; charset=utf-8", "No se encontró web/index.html");
                    return;
                }
                byte[] bytes = Files.readAllBytes(archivo);
                ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
                ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
                if ("HEAD".equalsIgnoreCase(ex.getRequestMethod())) {
                    ex.sendResponseHeaders(200, -1);
                    ex.close();
                } else {
                    ex.sendResponseHeaders(200, bytes.length);
                    try (OutputStream os = ex.getResponseBody()) {
                        os.write(bytes);
                    }
                }
                return;
            }
            enviarTexto(ex, 404, "text/plain; charset=utf-8", "Recurso no encontrado");
        } catch (Exception e) {
            enviarTexto(ex, 500, "text/plain; charset=utf-8", "Error interno: " + e.getMessage());
        }
    }

    private static Path resolverArchivoWeb(String nombre) {
        Path[] candidatos = {
                Path.of("web", nombre),
                Path.of("SistemaDeliveryChickenGood", "web", nombre)
        };
        for (Path p : candidatos) {
            if (Files.isRegularFile(p)) return p;
        }
        return null;
    }

    // ------------------- Router API REST -------------------

    private static void manejarApi(HttpExchange ex, int puerto) throws IOException {
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        String metodo = ex.getRequestMethod().toUpperCase(Locale.ROOT);
        String path = ex.getRequestURI().getPath();

        try {
            if ("POST".equals(metodo) && "/api/login".equals(path)) {
                apiLogin(ex);
                return;
            }
            if ("POST".equals(metodo) && "/api/logout".equals(path)) {
                apiLogout(ex);
                return;
            }

            Usuario u = autenticarRequest(ex);
            if (u == null) return;

            if ("GET".equals(metodo) && "/api/me".equals(path)) {
                enviarJson(ex, 200, Map.of(
                        "usuario", mapaUsuario(u),
                        "licencia", mapaLicencia(Seguridad.obtenerLicencia())
                ));
            } else if ("POST".equals(metodo) && "/api/cambiar-clave".equals(path)) {
                apiCambiarClave(ex, u);
            } else if ("/api/productos".equals(path) || path.startsWith("/api/productos/")) {
                apiProductos(ex, u, metodo, path);
            } else if ("/api/clientes".equals(path) || path.startsWith("/api/clientes/")) {
                apiClientes(ex, metodo, path);
            } else if ("/api/repartidores".equals(path) || path.startsWith("/api/repartidores/")) {
                apiRepartidores(ex, u, metodo, path);
            } else if ("/api/pedidos".equals(path) || path.startsWith("/api/pedidos/")) {
                apiPedidos(ex, metodo, path);
            } else if ("GET".equals(metodo) && "/api/reportes".equals(path)) {
                if (!requiereAdmin(ex, u)) return;
                apiReportes(ex);
            } else if ("/api/usuarios".equals(path) || path.startsWith("/api/usuarios/")) {
                if (!requiereSuperAdmin(ex, u)) return;
                apiUsuarios(ex, u, metodo, path);
            } else if (path.startsWith("/api/licencia")) {
                if (!requiereSuperAdmin(ex, u)) return;
                apiLicencia(ex, metodo, path);
            } else if ("GET".equals(metodo) && "/api/info-red".equals(path)) {
                if (!requiereSuperAdmin(ex, u)) return;
                enviarJson(ex, 200, Map.of(
                        "puerto", puerto,
                        "ruta", RUTA_CREADORA,
                        "creadora", CREADORA,
                        "ips", obtenerIpsLocales()
                ));
            } else {
                enviarJson(ex, 404, Map.of("error", "Ruta no encontrada: " + path));
            }
        } catch (IllegalArgumentException e) {
            enviarJson(ex, 400, Map.of("error", e.getMessage()));
        } catch (SQLException e) {
            int code = e.getErrorCode();
            String state = e.getSQLState();
            if (code == 547 || "23503".equals(state)) {
                enviarJson(ex, 409, Map.of("error", "No se puede eliminar: el registro tiene pedidos asociados."));
            } else if (code == 2627 || code == 2601 || "23505".equals(state)) {
                enviarJson(ex, 409, Map.of("error", "Ya existe un registro con ese identificador o nombre de usuario."));
            } else {
                enviarJson(ex, 500, Map.of("error", "Error de base de datos: " + e.getMessage()));
            }
        } catch (Exception e) {
            enviarJson(ex, 500, Map.of("error", "Error interno: " + e.getMessage()));
        }
    }

    // ------------------- Autenticación y sesiones -------------------

    private static void apiLogin(HttpExchange ex) throws Exception {
        Map<String, Object> body = leerJson(ex);
        String usuario = Json.str(body, "usuario");
        String claveStr = Json.str(body, "clave");
        if (usuario.isEmpty() || claveStr.isEmpty()) {
            enviarJson(ex, 400, Map.of("error", "Ingrese su usuario y contraseña."));
            return;
        }
        char[] clave = claveStr.toCharArray();
        try {
            Seguridad.ResultadoLogin res = Seguridad.autenticar(usuario, clave);
            if (!res.ok()) {
                enviarJson(ex, 401, Map.of("error", res.mensajeError()));
                return;
            }
            String token = generarToken();
            SESIONES.put(token, new SesionWeb(res.usuario(), Instant.now().plusSeconds(TIMEOUT_SESION_SEG)));
            ex.getResponseHeaders().add("Set-Cookie",
                    COOKIE_SESION + "=" + token + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=" + TIMEOUT_SESION_SEG);
            enviarJson(ex, 200, Map.of(
                    "usuario", mapaUsuario(res.usuario()),
                    "licencia", mapaLicencia(Seguridad.obtenerLicencia())
            ));
        } finally {
            Arrays.fill(clave, '\0');
        }
    }

    private static void apiLogout(HttpExchange ex) throws IOException {
        String token = extraerToken(ex);
        if (token != null) SESIONES.remove(token);
        ex.getResponseHeaders().add("Set-Cookie",
                COOKIE_SESION + "=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0");
        enviarJson(ex, 200, Map.of("ok", true));
    }

    private static Usuario autenticarRequest(HttpExchange ex) throws Exception {
        String token = extraerToken(ex);
        if (token == null) {
            enviarJson(ex, 401, Map.of("error", "Sesión no iniciada."));
            return null;
        }
        SesionWeb s = SESIONES.get(token);
        if (s == null || Instant.now().isAfter(s.expiraSesion())) {
            SESIONES.remove(token);
            enviarJson(ex, 401, Map.of("error", "Su sesión ha expirado. Inicie sesión nuevamente."));
            return null;
        }
        SESIONES.put(token, new SesionWeb(s.usuario(), Instant.now().plusSeconds(TIMEOUT_SESION_SEG)));

        if (!s.usuario().esSuperAdmin()) {
            String bloqueo = Seguridad.verificarVigenciaSesion(s.usuario());
            if (bloqueo != null) {
                SESIONES.remove(token);
                enviarJson(ex, 401, Map.of("error", bloqueo));
                return null;
            }
        }
        return s.usuario();
    }

    private static boolean requiereAdmin(HttpExchange ex, Usuario u) throws IOException {
        if (!u.esAdmin()) {
            enviarJson(ex, 403, Map.of("error", "Requiere permisos de Administrador."));
            return false;
        }
        return true;
    }

    private static boolean requiereSuperAdmin(HttpExchange ex, Usuario u) throws IOException {
        if (!u.esSuperAdmin()) {
            enviarJson(ex, 403, Map.of("error", "Acceso exclusivo del Super Administrador."));
            return false;
        }
        return true;
    }

    private static void apiCambiarClave(HttpExchange ex, Usuario u) throws Exception {
        Map<String, Object> body = leerJson(ex);
        char[] actual = Json.str(body, "claveActual").toCharArray();
        char[] nueva = Json.str(body, "claveNueva").toCharArray();
        try {
            if (nueva.length < Seguridad.MIN_LONGITUD_CLAVE) {
                enviarJson(ex, 400, Map.of("error", "La nueva contraseña debe tener al menos " + Seguridad.MIN_LONGITUD_CLAVE + " caracteres."));
                return;
            }
            if (!Seguridad.cambiarClavePropia(u.id(), actual, nueva)) {
                enviarJson(ex, 400, Map.of("error", "La contraseña actual es incorrecta."));
                return;
            }
            enviarJson(ex, 200, Map.of("ok", true, "mensaje", "Contraseña actualizada correctamente."));
        } finally {
            Arrays.fill(actual, '\0');
            Arrays.fill(nueva, '\0');
        }
    }

    // ------------------- Productos -------------------

    private static void apiProductos(HttpExchange ex, Usuario u, String metodo, String path) throws Exception {
        if ("GET".equals(metodo) && "/api/productos".equals(path)) {
            enviarJson(ex, 200, consultarLista(
                    "SELECT IdProducto AS id, Nombre AS nombre, Categoria AS categoria, Precio AS precio, Stock AS stock "
                    + "FROM Productos ORDER BY IdProducto"));
            return;
        }
        if (!requiereAdmin(ex, u)) return;

        if ("POST".equals(metodo) && "/api/productos".equals(path)) {
            Map<String, Object> b = leerJson(ex);
            String nombre = reqStr(b, "nombre", "Nombre");
            String cat = reqStr(b, "categoria", "Categoría");
            BigDecimal precio = Json.decimal(b, "precio");
            int stock = Json.entero(b, "stock", -1);
            if (precio.signum() < 0 || stock < 0) throw new IllegalArgumentException("Precio y stock deben ser >= 0.");
            ejecutarUpdate("INSERT INTO Productos (Nombre, Categoria, Precio, Stock) VALUES (?, ?, ?, ?)",
                    nombre, cat, precio, stock);
            enviarJson(ex, 201, Map.of("ok", true));
        } else if ("PUT".equals(metodo)) {
            int id = extraerId(path, "/api/productos/");
            Map<String, Object> b = leerJson(ex);
            String nombre = reqStr(b, "nombre", "Nombre");
            String cat = reqStr(b, "categoria", "Categoría");
            BigDecimal precio = Json.decimal(b, "precio");
            int stock = Json.entero(b, "stock", -1);
            if (precio.signum() < 0 || stock < 0) throw new IllegalArgumentException("Precio y stock deben ser >= 0.");
            ejecutarUpdate("UPDATE Productos SET Nombre = ?, Categoria = ?, Precio = ?, Stock = ? WHERE IdProducto = ?",
                    nombre, cat, precio, stock, id);
            enviarJson(ex, 200, Map.of("ok", true));
        } else if ("DELETE".equals(metodo)) {
            int id = extraerId(path, "/api/productos/");
            ejecutarUpdate("DELETE FROM Productos WHERE IdProducto = ?", id);
            enviarJson(ex, 200, Map.of("ok", true));
        } else {
            enviarJson(ex, 405, Map.of("error", "Método no permitido"));
        }
    }

    // ------------------- Clientes -------------------

    private static void apiClientes(HttpExchange ex, String metodo, String path) throws Exception {
        if ("GET".equals(metodo) && "/api/clientes".equals(path)) {
            enviarJson(ex, 200, consultarLista(
                    "SELECT IdCliente AS id, Nombre AS nombre, Telefono AS telefono, Direccion AS direccion "
                    + "FROM Clientes ORDER BY IdCliente"));
        } else if ("POST".equals(metodo) && "/api/clientes".equals(path)) {
            Map<String, Object> b = leerJson(ex);
            ejecutarUpdate("INSERT INTO Clientes (Nombre, Telefono, Direccion) VALUES (?, ?, ?)",
                    reqStr(b, "nombre", "Nombre"), reqStr(b, "telefono", "Teléfono"), reqStr(b, "direccion", "Dirección"));
            enviarJson(ex, 201, Map.of("ok", true));
        } else if ("PUT".equals(metodo)) {
            int id = extraerId(path, "/api/clientes/");
            Map<String, Object> b = leerJson(ex);
            ejecutarUpdate("UPDATE Clientes SET Nombre = ?, Telefono = ?, Direccion = ? WHERE IdCliente = ?",
                    reqStr(b, "nombre", "Nombre"), reqStr(b, "telefono", "Teléfono"), reqStr(b, "direccion", "Dirección"), id);
            enviarJson(ex, 200, Map.of("ok", true));
        } else if ("DELETE".equals(metodo)) {
            int id = extraerId(path, "/api/clientes/");
            ejecutarUpdate("DELETE FROM Clientes WHERE IdCliente = ?", id);
            enviarJson(ex, 200, Map.of("ok", true));
        } else {
            enviarJson(ex, 405, Map.of("error", "Método no permitido"));
        }
    }

    // ------------------- Repartidores -------------------

    private static void apiRepartidores(HttpExchange ex, Usuario u, String metodo, String path) throws Exception {
        if ("GET".equals(metodo) && "/api/repartidores".equals(path)) {
            enviarJson(ex, 200, consultarLista(
                    "SELECT IdRepartidor AS id, Nombre AS nombre, Telefono AS telefono, Estado AS estado "
                    + "FROM Repartidores ORDER BY IdRepartidor"));
            return;
        }
        if (!requiereAdmin(ex, u)) return;

        if ("POST".equals(metodo) && "/api/repartidores".equals(path)) {
            Map<String, Object> b = leerJson(ex);
            ejecutarUpdate("INSERT INTO Repartidores (Nombre, Telefono) VALUES (?, ?)",
                    reqStr(b, "nombre", "Nombre"), reqStr(b, "telefono", "Teléfono"));
            enviarJson(ex, 201, Map.of("ok", true));
        } else if ("PUT".equals(metodo)) {
            int id = extraerId(path, "/api/repartidores/");
            Map<String, Object> b = leerJson(ex);
            ejecutarUpdate("UPDATE Repartidores SET Nombre = ?, Telefono = ? WHERE IdRepartidor = ?",
                    reqStr(b, "nombre", "Nombre"), reqStr(b, "telefono", "Teléfono"), id);
            enviarJson(ex, 200, Map.of("ok", true));
        } else if ("DELETE".equals(metodo)) {
            int id = extraerId(path, "/api/repartidores/");
            ejecutarUpdate("DELETE FROM Repartidores WHERE IdRepartidor = ?", id);
            enviarJson(ex, 200, Map.of("ok", true));
        } else {
            enviarJson(ex, 405, Map.of("error", "Método no permitido"));
        }
    }

    // ------------------- Pedidos y Seguimiento -------------------

    @SuppressWarnings("unchecked")
    private static void apiPedidos(HttpExchange ex, String metodo, String path) throws Exception {
        if ("GET".equals(metodo) && "/api/pedidos".equals(path)) {
            List<Map<String, Object>> filas = new ArrayList<>();
            try (Connection cn = ConexionBD.getConexion();
                 Statement st = cn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT p.IdPedido, p.Fecha, c.Nombre, c.Direccion, COALESCE(r.Nombre, '-'), p.Total, p.Estado "
                         + "FROM Pedidos p JOIN Clientes c ON c.IdCliente = p.IdCliente "
                         + "LEFT JOIN Repartidores r ON r.IdRepartidor = p.IdRepartidor "
                         + "ORDER BY p.IdPedido DESC")) {
                while (rs.next()) {
                    Timestamp ts = rs.getTimestamp(2);
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getInt(1));
                    m.put("fecha", ts == null ? "" : Seguridad.FMT_ISO_MIN.format(ts.toLocalDateTime()));
                    m.put("cliente", rs.getString(3));
                    m.put("direccion", rs.getString(4));
                    m.put("repartidor", rs.getString(5));
                    m.put("total", rs.getBigDecimal(6));
                    m.put("estado", rs.getString(7));
                    filas.add(m);
                }
            }
            enviarJson(ex, 200, filas);
            return;
        }
        if ("GET".equals(metodo) && path.endsWith("/detalle")) {
            int id = Integer.parseInt(path.substring("/api/pedidos/".length(), path.length() - "/detalle".length()));
            enviarJson(ex, 200, consultarLista(
                    "SELECT pr.Nombre AS producto, d.Cantidad AS cantidad, d.Precio AS precio, d.Subtotal AS subtotal "
                    + "FROM DetallePedido d JOIN Productos pr ON pr.IdProducto = d.IdProducto WHERE d.IdPedido = ?", id));
            return;
        }
        if ("POST".equals(metodo) && "/api/pedidos".equals(path)) {
            Map<String, Object> b = leerJson(ex);
            int idCliente = Json.entero(b, "idCliente", -1);
            if (idCliente <= 0) throw new IllegalArgumentException("Seleccione un cliente válido.");
            Object rawItems = b.get("items");
            if (!(rawItems instanceof List<?> lista) || lista.isEmpty()) {
                throw new IllegalArgumentException("Agregue al menos un producto al pedido.");
            }

            try (Connection cn = ConexionBD.getConexion()) {
                cn.setAutoCommit(false);
                try {
                    Map<Integer, Integer> cantidades = new LinkedHashMap<>();
                    for (Object o : lista) {
                        Map<String, Object> it = (Map<String, Object>) o;
                        int idProd = Json.entero(it, "idProducto", -1);
                        int cant = Json.entero(it, "cantidad", 0);
                        if (idProd <= 0 || cant <= 0) throw new IllegalArgumentException("Producto o cantidad inválidos.");
                        cantidades.merge(idProd, cant, Integer::sum);
                    }

                    double total = 0;
                    List<Object[]> lineas = new ArrayList<>();
                    try (PreparedStatement psProd = cn.prepareStatement(
                            "SELECT Nombre, Precio FROM Productos WHERE IdProducto = ?")) {
                        for (Map.Entry<Integer, Integer> entry : cantidades.entrySet()) {
                            psProd.setInt(1, entry.getKey());
                            try (ResultSet rs = psProd.executeQuery()) {
                                if (!rs.next()) throw new IllegalArgumentException("Producto no encontrado: " + entry.getKey());
                                String nombreProd = rs.getString(1);
                                double precio = rs.getDouble(2);
                                int cant = entry.getValue();
                                double sub = Util.redondear(precio * cant);
                                total = Util.redondear(total + sub);
                                lineas.add(new Object[]{entry.getKey(), nombreProd, cant, precio, sub});
                            }
                        }
                    }

                    int idPedido;
                    try (PreparedStatement ps = cn.prepareStatement(
                            "INSERT INTO Pedidos (IdCliente, Total) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                        ps.setInt(1, idCliente);
                        ps.setDouble(2, total);
                        ps.executeUpdate();
                        try (ResultSet rs = ps.getGeneratedKeys()) {
                            rs.next();
                            idPedido = rs.getInt(1);
                        }
                    }

                    try (PreparedStatement det = cn.prepareStatement(
                            "INSERT INTO DetallePedido (IdPedido, IdProducto, Cantidad, Precio, Subtotal) VALUES (?,?,?,?,?)");
                         PreparedStatement stock = cn.prepareStatement(
                                 "UPDATE Productos SET Stock = Stock - ? WHERE IdProducto = ? AND Stock >= ?")) {
                        for (Object[] ln : lineas) {
                            int idProd = (int) ln[0];
                            String nombreProd = (String) ln[1];
                            int cant = (int) ln[2];
                            double precio = (double) ln[3];
                            double sub = (double) ln[4];

                            stock.setInt(1, cant);
                            stock.setInt(2, idProd);
                            stock.setInt(3, cant);
                            if (stock.executeUpdate() == 0) {
                                throw new IllegalArgumentException("Stock insuficiente para: " + nombreProd);
                            }
                            det.setInt(1, idPedido);
                            det.setInt(2, idProd);
                            det.setInt(3, cant);
                            det.setDouble(4, precio);
                            det.setDouble(5, sub);
                            det.executeUpdate();
                        }
                    }
                    cn.commit();
                    enviarJson(ex, 201, Map.of("ok", true, "idPedido", idPedido, "total", total));
                } catch (Exception err) {
                    cn.rollback();
                    throw err;
                }
            }
            return;
        }
        if ("POST".equals(metodo) && path.endsWith("/estado")) {
            int id = Integer.parseInt(path.substring("/api/pedidos/".length(), path.length() - "/estado".length()));
            Map<String, Object> b = leerJson(ex);
            String accion = Json.str(b, "accion").toUpperCase(Locale.ROOT);
            int idRepartidor = Json.entero(b, "idRepartidor", -1);

            try (Connection cn = ConexionBD.getConexion()) {
                cn.setAutoCommit(false);
                try {
                    String estadoActual;
                    try (PreparedStatement ps = cn.prepareStatement("SELECT Estado FROM Pedidos WHERE IdPedido = ?")) {
                        ps.setInt(1, id);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) throw new IllegalArgumentException("Pedido no encontrado.");
                            estadoActual = rs.getString(1);
                        }
                    }

                    switch (accion) {
                        case "ENVIAR" -> {
                            if (!"Pendiente".equals(estadoActual))
                                throw new IllegalArgumentException("Solo se puede enviar un pedido en estado Pendiente.");
                            if (idRepartidor <= 0)
                                throw new IllegalArgumentException("Seleccione un repartidor disponible.");
                            ejecutarTx(cn, "UPDATE Pedidos SET Estado = 'En camino', IdRepartidor = ? WHERE IdPedido = ?", idRepartidor, id);
                            ejecutarTx(cn, "UPDATE Repartidores SET Estado = 'En ruta' WHERE IdRepartidor = ?", idRepartidor);
                        }
                        case "ENTREGAR" -> {
                            if (!"En camino".equals(estadoActual))
                                throw new IllegalArgumentException("Solo se puede entregar un pedido que está En camino.");
                            ejecutarTx(cn, "UPDATE Repartidores SET Estado = 'Disponible' WHERE IdRepartidor = (SELECT IdRepartidor FROM Pedidos WHERE IdPedido = ?)", id);
                            ejecutarTx(cn, "UPDATE Pedidos SET Estado = 'Entregado' WHERE IdPedido = ?", id);
                        }
                        case "CANCELAR" -> {
                            if ("Entregado".equals(estadoActual) || "Cancelado".equals(estadoActual))
                                throw new IllegalArgumentException("Este pedido ya no se puede cancelar.");
                            ejecutarTx(cn, "UPDATE Repartidores SET Estado = 'Disponible' WHERE IdRepartidor = (SELECT IdRepartidor FROM Pedidos WHERE IdPedido = ?)", id);
                            // Devolver stock de manera portable (SQL Server + H2)
                            try (PreparedStatement selDet = cn.prepareStatement(
                                    "SELECT IdProducto, Cantidad FROM DetallePedido WHERE IdPedido = ?");
                                 PreparedStatement updStock = cn.prepareStatement(
                                         "UPDATE Productos SET Stock = Stock + ? WHERE IdProducto = ?")) {
                                selDet.setInt(1, id);
                                try (ResultSet rs = selDet.executeQuery()) {
                                    while (rs.next()) {
                                        updStock.setInt(1, rs.getInt(2));
                                        updStock.setInt(2, rs.getInt(1));
                                        updStock.executeUpdate();
                                    }
                                }
                            }
                            ejecutarTx(cn, "UPDATE Pedidos SET Estado = 'Cancelado' WHERE IdPedido = ?", id);
                        }
                        default -> throw new IllegalArgumentException("Acción desconocida: " + accion);
                    }
                    cn.commit();
                    enviarJson(ex, 200, Map.of("ok", true));
                } catch (Exception err) {
                    cn.rollback();
                    throw err;
                }
            }
            return;
        }
        enviarJson(ex, 405, Map.of("error", "Método no permitido"));
    }

    // ------------------- Reportes -------------------

    private static void apiReportes(HttpExchange ex) throws Exception {
        double ventasHoy;
        int pedidosHoy;
        int pendientes;
        try (Connection cn = ConexionBD.getConexion();
             Statement st = cn.createStatement()) {
            try (ResultSet rs = st.executeQuery(
                    "SELECT COALESCE(SUM(Total), 0), COUNT(*) FROM Pedidos "
                    + "WHERE Estado <> 'Cancelado' AND CAST(Fecha AS DATE) = CAST(CURRENT_TIMESTAMP AS DATE)")) {
                rs.next();
                ventasHoy = rs.getDouble(1);
                pedidosHoy = rs.getInt(2);
            }
            try (ResultSet rs = st.executeQuery(
                    "SELECT COUNT(*) FROM Pedidos WHERE Estado IN ('Pendiente', 'En camino')")) {
                rs.next();
                pendientes = rs.getInt(1);
            }
        }
        String sqlTop = ConexionBD.esH2()
                ? "SELECT pr.Nombre AS producto, SUM(d.Cantidad) AS unidades, SUM(d.Subtotal) AS ingresos "
                  + "FROM DetallePedido d JOIN Pedidos p ON p.IdPedido = d.IdPedido "
                  + "JOIN Productos pr ON pr.IdProducto = d.IdProducto "
                  + "WHERE p.Estado <> 'Cancelado' GROUP BY pr.Nombre ORDER BY SUM(d.Cantidad) DESC FETCH FIRST 10 ROWS ONLY"
                : "SELECT TOP 10 pr.Nombre AS producto, SUM(d.Cantidad) AS unidades, SUM(d.Subtotal) AS ingresos "
                  + "FROM DetallePedido d JOIN Pedidos p ON p.IdPedido = d.IdPedido "
                  + "JOIN Productos pr ON pr.IdProducto = d.IdProducto "
                  + "WHERE p.Estado <> 'Cancelado' GROUP BY pr.Nombre ORDER BY SUM(d.Cantidad) DESC";
        enviarJson(ex, 200, Map.of(
                "ventasHoy", ventasHoy,
                "pedidosHoy", pedidosHoy,
                "pendientes", pendientes,
                "topProductos", consultarLista(sqlTop)
        ));
    }

    // ------------------- Usuarios (solo SUPERADMIN) -------------------

    private static void apiUsuarios(HttpExchange ex, Usuario sesion, String metodo, String path) throws Exception {
        if ("GET".equals(metodo) && "/api/usuarios".equals(path)) {
            List<Map<String, Object>> filas = new ArrayList<>();
            try (Connection cn = ConexionBD.getConexion();
                 Statement st = cn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT IdUsuario, Nombre, Usuario, Rol, Activo, ExpiraEn, CURRENT_TIMESTAMP AS Ahora "
                         + "FROM Usuarios ORDER BY IdUsuario")) {
                while (rs.next()) {
                    Timestamp tsExp = rs.getTimestamp("ExpiraEn");
                    LocalDateTime exp = tsExp == null ? null : tsExp.toLocalDateTime();
                    LocalDateTime ahora = rs.getTimestamp("Ahora").toLocalDateTime();
                    boolean vencido = exp != null && !exp.isAfter(ahora);
                    String expStr = exp == null ? null : Seguridad.FMT_ISO_MIN.format(exp);
                    String vig = exp == null ? "Permanente"
                            : (vencido ? "Vencido (" + expStr + ")" : "Prueba hasta " + expStr);
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getInt("IdUsuario"));
                    m.put("nombre", rs.getString("Nombre"));
                    m.put("usuario", rs.getString("Usuario"));
                    m.put("rol", rs.getString("Rol"));
                    m.put("activo", rs.getBoolean("Activo"));
                    m.put("expiraEn", expStr);
                    m.put("vigencia", vig);
                    m.put("vencido", vencido);
                    filas.add(m);
                }
            }
            enviarJson(ex, 200, filas);
            return;
        }
        if ("POST".equals(metodo) && path.endsWith("/temporal")) {
            int id = Integer.parseInt(path.substring("/api/usuarios/".length(), path.length() - "/temporal".length()));
            Map<String, Object> b = leerJson(ex);
            String accion = Json.str(b, "accion").toUpperCase(Locale.ROOT);
            try (Connection cn = ConexionBD.getConexion()) {
                LocalDateTime ahora = Seguridad.ahoraServidor(cn);
                switch (accion) {
                    case "EXTENDER" -> {
                        int dias = Json.entero(b, "dias", 7);
                        if (dias < 1 || dias > 365) throw new IllegalArgumentException("Los días deben estar entre 1 y 365.");
                        LocalDateTime base = ahora;
                        try (PreparedStatement sel = cn.prepareStatement("SELECT ExpiraEn FROM Usuarios WHERE IdUsuario = ?")) {
                            sel.setInt(1, id);
                            try (ResultSet rs = sel.executeQuery()) {
                                if (rs.next() && rs.getTimestamp(1) != null) {
                                    LocalDateTime actual = rs.getTimestamp(1).toLocalDateTime();
                                    if (actual.isAfter(ahora)) base = actual;
                                }
                            }
                        }
                        ejecutarTx(cn, "UPDATE Usuarios SET Activo = ?, ExpiraEn = ? WHERE IdUsuario = ? AND Rol <> 'SUPERADMIN'",
                                true, Timestamp.valueOf(base.plusDays(dias)), id);
                    }
                    case "PERMANENTE" -> ejecutarTx(cn, "UPDATE Usuarios SET ExpiraEn = NULL WHERE IdUsuario = ?", id);
                    case "FINALIZAR" -> ejecutarTx(cn,
                            "UPDATE Usuarios SET ExpiraEn = ? WHERE IdUsuario = ? AND Rol <> 'SUPERADMIN'",
                            Timestamp.valueOf(ahora.minusMinutes(1)), id);
                    default -> throw new IllegalArgumentException("Acción desconocida.");
                }
            }
            enviarJson(ex, 200, Map.of("ok", true));
            return;
        }
        if ("POST".equals(metodo) && "/api/usuarios".equals(path)) {
            Map<String, Object> b = leerJson(ex);
            String nombre = reqStr(b, "nombre", "Nombre completo");
            String usuario = reqStr(b, "usuario", "Usuario");
            if (usuario.contains(" ")) throw new IllegalArgumentException("El usuario no puede contener espacios.");
            String rol = validarRol(Json.str(b, "rol"));
            boolean activo = Json.bool(b, "activo", true);
            int diasPrueba = Usuario.ROL_SUPERADMIN.equals(rol) ? 0 : Json.entero(b, "diasPrueba", 0);
            char[] clave = Json.str(b, "clave").toCharArray();
            try {
                if (clave.length < Seguridad.MIN_LONGITUD_CLAVE) {
                    throw new IllegalArgumentException("La contraseña debe tener al menos " + Seguridad.MIN_LONGITUD_CLAVE + " caracteres.");
                }
                try (Connection cn = ConexionBD.getConexion();
                     PreparedStatement ps = cn.prepareStatement(
                             "INSERT INTO Usuarios (Nombre, Usuario, ClaveHash, Rol, Activo, ExpiraEn) VALUES (?, ?, ?, ?, ?, ?)")) {
                    Timestamp exp = diasPrueba > 0 ? Timestamp.valueOf(Seguridad.ahoraServidor(cn).plusDays(diasPrueba)) : null;
                    ps.setString(1, nombre);
                    ps.setString(2, usuario);
                    ps.setString(3, Seguridad.hashClave(clave));
                    ps.setString(4, rol);
                    ps.setBoolean(5, activo);
                    if (exp != null) ps.setTimestamp(6, exp);
                    else ps.setNull(6, Types.TIMESTAMP);
                    ps.executeUpdate();
                }
                enviarJson(ex, 201, Map.of("ok", true));
            } finally {
                Arrays.fill(clave, '\0');
            }
            return;
        }
        if ("PUT".equals(metodo)) {
            int id = extraerId(path, "/api/usuarios/");
            Map<String, Object> b = leerJson(ex);
            String nombre = reqStr(b, "nombre", "Nombre completo");
            String usuario = reqStr(b, "usuario", "Usuario");
            if (usuario.contains(" ")) throw new IllegalArgumentException("El usuario no puede contener espacios.");
            String rol = validarRol(Json.str(b, "rol"));
            boolean activo = Json.bool(b, "activo", true);
            String vigModo = Json.str(b, "vigenciaModo").toUpperCase(Locale.ROOT);
            int diasPrueba = Json.entero(b, "diasPrueba", 0);
            if (Usuario.ROL_SUPERADMIN.equals(rol)) vigModo = "PERMANENTE";

            if (id == sesion.id() && (!activo || !Usuario.ROL_SUPERADMIN.equals(rol))) {
                throw new IllegalArgumentException("No puede desactivar ni quitar el rol SUPERADMIN a su propia cuenta.");
            }

            char[] clave = Json.str(b, "clave").toCharArray();
            try {
                boolean cambiarClave = clave.length > 0;
                if (cambiarClave && clave.length < Seguridad.MIN_LONGITUD_CLAVE) {
                    throw new IllegalArgumentException("La nueva contraseña debe tener al menos " + Seguridad.MIN_LONGITUD_CLAVE + " caracteres.");
                }
                try (Connection cn = ConexionBD.getConexion()) {
                    if (esUltimoSuperAdminActivo(cn, id) && (!activo || !Usuario.ROL_SUPERADMIN.equals(rol))) {
                        throw new IllegalArgumentException("Debe existir al menos un Super Administrador activo.");
                    }
                    StringBuilder sql = new StringBuilder("UPDATE Usuarios SET Nombre = ?, Usuario = ?, Rol = ?, Activo = ?");
                    if (cambiarClave) sql.append(", ClaveHash = ?");
                    if ("PERMANENTE".equals(vigModo)) sql.append(", ExpiraEn = NULL");
                    else if ("DIAS".equals(vigModo) && diasPrueba > 0) sql.append(", ExpiraEn = ?");
                    sql.append(" WHERE IdUsuario = ?");

                    Timestamp nuevaExp = ("DIAS".equals(vigModo) && diasPrueba > 0)
                            ? Timestamp.valueOf(Seguridad.ahoraServidor(cn).plusDays(diasPrueba))
                            : null;

                    try (PreparedStatement ps = cn.prepareStatement(sql.toString())) {
                        int i = 1;
                        ps.setString(i++, nombre);
                        ps.setString(i++, usuario);
                        ps.setString(i++, rol);
                        ps.setBoolean(i++, activo);
                        if (cambiarClave) ps.setString(i++, Seguridad.hashClave(clave));
                        if (nuevaExp != null) ps.setTimestamp(i++, nuevaExp);
                        ps.setInt(i, id);
                        ps.executeUpdate();
                    }
                }
                enviarJson(ex, 200, Map.of("ok", true));
            } finally {
                Arrays.fill(clave, '\0');
            }
            return;
        }
        if ("DELETE".equals(metodo)) {
            int id = extraerId(path, "/api/usuarios/");
            if (id == sesion.id()) throw new IllegalArgumentException("No puede eliminar su propia cuenta activa.");
            try (Connection cn = ConexionBD.getConexion()) {
                if (esUltimoSuperAdminActivo(cn, id)) {
                    throw new IllegalArgumentException("No se puede eliminar al último Super Administrador activo.");
                }
                ejecutarTx(cn, "DELETE FROM Usuarios WHERE IdUsuario = ?", id);
            }
            enviarJson(ex, 200, Map.of("ok", true));
            return;
        }
        enviarJson(ex, 405, Map.of("error", "Método no permitido"));
    }

    // ------------------- Licencia / Periodo de prueba (solo SUPERADMIN) -------------------

    private static void apiLicencia(HttpExchange ex, String metodo, String path) throws Exception {
        if ("GET".equals(metodo) && "/api/licencia".equals(path)) {
            Seguridad.EstadoLicencia lic = Seguridad.obtenerLicencia();
            List<Map<String, Object>> temporales = new ArrayList<>();
            try (Connection cn = ConexionBD.getConexion();
                 Statement st = cn.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT IdUsuario, Nombre, Usuario, Rol, Activo, ExpiraEn, CURRENT_TIMESTAMP AS Ahora "
                         + "FROM Usuarios WHERE ExpiraEn IS NOT NULL ORDER BY ExpiraEn ASC")) {
                while (rs.next()) {
                    LocalDateTime exp = rs.getTimestamp("ExpiraEn").toLocalDateTime();
                    LocalDateTime ahora = rs.getTimestamp("Ahora").toLocalDateTime();
                    boolean activo = rs.getBoolean("Activo");
                    String est = !activo ? "Inactivo" : (!exp.isAfter(ahora) ? "Prueba vencida" : "Vigente");
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", rs.getInt("IdUsuario"));
                    m.put("nombre", rs.getString("Nombre"));
                    m.put("usuario", rs.getString("Usuario"));
                    m.put("rol", rs.getString("Rol"));
                    m.put("vence", Seguridad.FMT_ISO_MIN.format(exp));
                    m.put("estado", est);
                    temporales.add(m);
                }
            }
            enviarJson(ex, 200, Map.of("licencia", mapaLicencia(lic), "temporales", temporales));
        } else if ("POST".equals(metodo) && "/api/licencia/prueba".equals(path)) {
            Map<String, Object> b = leerJson(ex);
            int dias = Json.entero(b, "dias", 15);
            if (dias < 1 || dias > 365) throw new IllegalArgumentException("Los días deben estar entre 1 y 365.");
            Seguridad.activarPruebaSistema(dias, Json.str(b, "observacion"));
            enviarJson(ex, 200, Map.of("ok", true, "licencia", mapaLicencia(Seguridad.obtenerLicencia())));
        } else if ("POST".equals(metodo) && "/api/licencia/extender".equals(path)) {
            Map<String, Object> b = leerJson(ex);
            int dias = Json.entero(b, "dias", 7);
            if (dias < 1 || dias > 365) throw new IllegalArgumentException("Los días deben estar entre 1 y 365.");
            Seguridad.extenderPruebaSistema(dias);
            enviarJson(ex, 200, Map.of("ok", true, "licencia", mapaLicencia(Seguridad.obtenerLicencia())));
        } else if ("POST".equals(metodo) && "/api/licencia/permanente".equals(path)) {
            Map<String, Object> b = leerJson(ex);
            Seguridad.activarLicenciaPermanente(Json.str(b, "observacion"));
            enviarJson(ex, 200, Map.of("ok", true, "licencia", mapaLicencia(Seguridad.obtenerLicencia())));
        } else {
            enviarJson(ex, 405, Map.of("error", "Método no permitido"));
        }
    }

    // ------------------- Helpers -------------------

    private static Map<String, Object> mapaUsuario(Usuario u) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.id());
        m.put("nombre", u.nombre());
        m.put("usuario", u.usuario());
        m.put("rol", u.rol());
        m.put("esSuperAdmin", u.esSuperAdmin());
        m.put("esAdmin", u.esAdmin());
        m.put("expiraEn", u.expiraEn() == null ? null : Seguridad.FMT_FECHA_HORA.format(u.expiraEn()));
        return m;
    }

    private static Map<String, Object> mapaLicencia(Seguridad.EstadoLicencia lic) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("modo", lic.modo());
        m.put("esPrueba", lic.esPrueba());
        m.put("vencida", lic.estaVencida());
        m.put("fechaInicio", lic.fechaInicio() == null ? null : Seguridad.FMT_FECHA_HORA.format(lic.fechaInicio()));
        m.put("fechaFin", lic.fechaFin() == null ? null : Seguridad.FMT_FECHA_HORA.format(lic.fechaFin()));
        m.put("restante", lic.textoRestante());
        m.put("observacion", lic.observacion() == null ? "" : lic.observacion());
        return m;
    }

    private static String validarRol(String rol) {
        String r = rol.toUpperCase(Locale.ROOT);
        if (!Usuario.ROL_SUPERADMIN.equals(r) && !Usuario.ROL_ADMIN.equals(r) && !Usuario.ROL_OPERADOR.equals(r)) {
            throw new IllegalArgumentException("Rol no válido: " + rol);
        }
        return r;
    }

    private static boolean esUltimoSuperAdminActivo(Connection cn, int idUsuario) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement("SELECT Rol, Activo FROM Usuarios WHERE IdUsuario = ?")) {
            ps.setInt(1, idUsuario);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return false;
                boolean eraSuper = Usuario.ROL_SUPERADMIN.equalsIgnoreCase(rs.getString("Rol")) && rs.getBoolean("Activo");
                return eraSuper && Seguridad.contarSuperAdminsActivos(cn) <= 1;
            }
        }
    }

    private static List<Map<String, Object>> consultarLista(String sql, Object... params) throws SQLException {
        List<Map<String, Object>> filas = new ArrayList<>();
        try (Connection cn = ConexionBD.getConexion();
             PreparedStatement ps = cn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                int cols = md.getColumnCount();
                while (rs.next()) {
                    Map<String, Object> fila = new LinkedHashMap<>();
                    for (int i = 1; i <= cols; i++) {
                        fila.put(md.getColumnLabel(i), rs.getObject(i));
                    }
                    filas.add(fila);
                }
            }
        }
        return filas;
    }

    private static void ejecutarUpdate(String sql, Object... params) throws SQLException {
        try (Connection cn = ConexionBD.getConexion()) {
            ejecutarTx(cn, sql, params);
        }
    }

    private static void ejecutarTx(Connection cn, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            ps.executeUpdate();
        }
    }

    private static String reqStr(Map<String, Object> b, String campo, String etiqueta) {
        String v = Json.str(b, campo);
        if (v.isEmpty()) throw new IllegalArgumentException("Complete el campo: " + etiqueta);
        return v;
    }

    private static int extraerId(String path, String prefijo) {
        try {
            return Integer.parseInt(path.substring(prefijo.length()));
        } catch (Exception e) {
            throw new IllegalArgumentException("ID inválido en ruta: " + path);
        }
    }

    private static Map<String, Object> leerJson(HttpExchange ex) throws IOException {
        try (InputStream is = ex.getRequestBody()) {
            String raw = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            return Json.parseObject(raw);
        }
    }

    private static void enviarJson(HttpExchange ex, int status, Object data) throws IOException {
        byte[] bytes = Json.stringify(data).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static void enviarTexto(HttpExchange ex, int status, String tipo, String texto) throws IOException {
        byte[] bytes = texto.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", tipo);
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static String generarToken() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String extraerToken(HttpExchange ex) {
        List<String> cookies = ex.getRequestHeaders().get("Cookie");
        if (cookies != null) {
            for (String header : cookies) {
                for (String part : header.split(";")) {
                    String p = part.trim();
                    if (p.startsWith(COOKIE_SESION + "=")) {
                        return p.substring((COOKIE_SESION + "=").length()).trim();
                    }
                }
            }
        }
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            return auth.substring(7).trim();
        }
        return null;
    }

    private static List<String> obtenerIpsLocales() {
        List<String> ips = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces.hasMoreElements()) {
                NetworkInterface ni = ifaces.nextElement();
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) {
                        ips.add(addr.getHostAddress());
                    }
                }
            }
        } catch (Exception ignorada) {
        }
        return ips;
    }
}
