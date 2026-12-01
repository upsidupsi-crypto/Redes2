public enum MetodoHTTP {
    GET, POST, PUT, DELETE, DESCONOCIDO;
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
