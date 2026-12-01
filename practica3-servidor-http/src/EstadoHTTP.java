/**
 * Códigos de estado HTTP usados por el servidor, con su descripción oficial.
 */
public enum EstadoHTTP {
    OK(200, "OK"),
    CREATED(201, "Created"),
    BAD_REQUEST(400, "Bad Request"),
    FORBIDDEN(403, "Forbidden"),
    NOT_FOUND(404, "Not Found"),
    METHOD_NOT_ALLOWED(405, "Method Not Allowed"),
    INTERNAL_SERVER_ERROR(500, "Internal Server Error");

    private final int codigo;
    private final String descripcion;

    EstadoHTTP(int codigo, String descripcion) {
        this.codigo = codigo;
        this.descripcion = descripcion;
    }

    /** @return código numérico (p. ej. 404) */
    public int getCodigo() {
        return codigo;
    }

    /** @return frase descriptiva (p. ej. "Not Found") */
    public String getDescripcion() {
        return descripcion;
    }
}
