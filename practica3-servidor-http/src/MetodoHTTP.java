/**
 * Métodos HTTP soportados por el servidor.
 */
public enum MetodoHTTP {
    GET, POST, PUT, DELETE, DESCONOCIDO;

    /**
     * Convierte el texto del método de la línea de petición en el enum.
     * RFC 2616 §5.1.1: los métodos distinguen mayúsculas y minúsculas.
     *
     * @param texto método tal como llegó en la petición
     * @return el método correspondiente o {@link #DESCONOCIDO}
     */
    public static MetodoHTTP desde(String texto) {
        if (texto == null) {
            return DESCONOCIDO;
        }
        switch (texto) {
            case "GET":
                return GET;
            case "POST":
                return POST;
            case "PUT":
                return PUT;
            case "DELETE":
                return DELETE;
            default:
                return DESCONOCIDO;
        }
    }
}
