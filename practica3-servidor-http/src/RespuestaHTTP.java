import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Modelo de respuesta HTTP y serializador RFC 2616 a byte[].
 */
public final class RespuestaHTTP {

    private static final DateTimeFormatter FECHA_RFC1123 =
            DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", Locale.US);

    private final EstadoHTTP estado;
    private final String tipoContenido;
    private final byte[] cuerpo;
    private final Map<String, String> extras = new LinkedHashMap<>();

    private RespuestaHTTP(EstadoHTTP estado, byte[] cuerpo, String tipoContenido) {
        this.estado = estado;
        this.cuerpo = cuerpo == null ? new byte[0] : cuerpo;
        this.tipoContenido = tipoContenido;
    }

    /** Respuesta 200 con contenido binario. */
    public static RespuestaHTTP ok(byte[] cuerpo, String mime) {
        return new RespuestaHTTP(EstadoHTTP.OK, cuerpo, mime);
    }

    /** Respuesta con estado y contenido arbitrarios. */
    public static RespuestaHTTP conEstado(EstadoHTTP estado, byte[] cuerpo, String mime) {
        return new RespuestaHTTP(estado, cuerpo, mime);
    }

    /** Respuesta con cuerpo JSON (UTF-8). */
    public static RespuestaHTTP json(EstadoHTTP estado, String json) {
        return new RespuestaHTTP(estado, json.getBytes(StandardCharsets.UTF_8),
                TiposMIME.obtener("x.json"));
    }

    /** Respuesta de error con una pequeña página HTML. */
    public static RespuestaHTTP error(EstadoHTTP estado, String mensaje) {
        String html = "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>"
                + estado.getCodigo() + " " + estado.getDescripcion() + "</title></head><body><h1>"
                + estado.getCodigo() + " " + estado.getDescripcion() + "</h1><p>"
                + escaparHtml(mensaje) + "</p></body></html>";
        return new RespuestaHTTP(estado, html.getBytes(StandardCharsets.UTF_8),
                TiposMIME.obtener("x.html"));
    }

    /** Agrega un encabezado adicional (p. ej. Allow). */
    public RespuestaHTTP agregarEncabezado(String nombre, String valor) {
        extras.put(nombre, valor);
        return this;
    }

    public EstadoHTTP getEstado() {
        return estado;
    }

    public String getTipoContenido() {
        return tipoContenido;
    }

    public int getLongitudCuerpo() {
        return cuerpo.length;
    }

    /**
     * Serializa la respuesta: línea de estado, encabezados, línea vacía y cuerpo.
     *
     * @return bytes listos para escribirse en el socket
     */
    public byte[] aBytes() {
        StringBuilder sb = new StringBuilder();
        sb.append("HTTP/1.1 ").append(estado.getCodigo()).append(' ')
                .append(estado.getDescripcion()).append("\r\n");
        sb.append("Date: ").append(FECHA_RFC1123.format(ZonedDateTime.now(ZoneOffset.UTC))).append("\r\n");
        sb.append("Server: ServidorHTTP-Redes2/1.0\r\n");
        sb.append("Content-Type: ").append(tipoContenido).append("\r\n");
        sb.append("Content-Length: ").append(cuerpo.length).append("\r\n");
        for (Map.Entry<String, String> e : extras.entrySet()) {
            sb.append(e.getKey()).append(": ").append(e.getValue()).append("\r\n");
        }
        sb.append("Connection: close\r\n");
        sb.append("\r\n");
        byte[] cabecera = sb.toString().getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream salida = new ByteArrayOutputStream(cabecera.length + cuerpo.length);
        salida.write(cabecera, 0, cabecera.length);
        salida.write(cuerpo, 0, cuerpo.length);
        return salida.toByteArray();
    }

    private static String escaparHtml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
