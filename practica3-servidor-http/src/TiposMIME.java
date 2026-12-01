import java.util.Locale;
import java.util.Map;

/**
 * Mapeo de extensiones de archivo a tipos MIME.
 */
public final class TiposMIME {

    /** Tipo por defecto cuando la extensión es desconocida. */
    public static final String POR_DEFECTO = "application/octet-stream";

    private static final Map<String, String> TIPOS = Map.ofEntries(
            Map.entry("html", "text/html; charset=UTF-8"),
            Map.entry("htm", "text/html; charset=UTF-8"),
            Map.entry("css", "text/css; charset=UTF-8"),
            Map.entry("js", "application/javascript; charset=UTF-8"),
            Map.entry("json", "application/json; charset=UTF-8"),
            Map.entry("txt", "text/plain; charset=UTF-8"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("pdf", "application/pdf"));

    private TiposMIME() {
    }

    /**
     * Obtiene el tipo MIME a partir de la extensión de la ruta.
     *
     * @param ruta ruta o nombre de archivo
     * @return tipo MIME, o application/octet-stream si no se conoce
     */
    public static String obtener(String ruta) {
        if (ruta == null) {
            return POR_DEFECTO;
        }
        int punto = ruta.lastIndexOf('.');
        if (punto < 0 || punto == ruta.length() - 1) {
            return POR_DEFECTO;
        }
        String ext = ruta.substring(punto + 1).toLowerCase(Locale.ROOT);
        return TIPOS.getOrDefault(ext, POR_DEFECTO);
    }
}
