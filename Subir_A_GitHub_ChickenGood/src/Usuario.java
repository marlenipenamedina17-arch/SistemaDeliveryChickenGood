import java.time.LocalDateTime;

/** Representa un usuario autenticado del sistema. */
public record Usuario(int id, String nombre, String usuario, String rol, boolean activo, LocalDateTime expiraEn) {

    public static final String ROL_SUPERADMIN = "SUPERADMIN";
    public static final String ROL_ADMIN = "ADMIN";
    public static final String ROL_OPERADOR = "OPERADOR";

    public boolean esSuperAdmin() {
        return ROL_SUPERADMIN.equalsIgnoreCase(rol);
    }

    public boolean esAdmin() {
        return esSuperAdmin() || ROL_ADMIN.equalsIgnoreCase(rol);
    }

    public boolean esTemporal() {
        return expiraEn != null;
    }
}
