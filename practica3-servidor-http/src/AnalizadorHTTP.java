import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Analizador binario de peticiones HTTP (RFC 2616).
 * Lee encabezados hasta CRLF CRLF y luego exactamente Content-Length bytes de cuerpo.
 * Nunca usa lectores de texto sobre el flujo, para no corromper datos binarios.
 */
public final class AnalizadorHTTP {

    /** Tamaño máximo del bloque de encabezados: 8 KB. */
    public static final int MAX_ENCABEZADOS = 8192;
    /** Tamaño máximo del cuerpo: 20 MB. */
    public static final int MAX_CUERPO = 20 * 1024 * 1024;

    /** Petición mal formada (se responde 400). */
    public static class PeticionInvalidaException extends Exception {
        private static final long serialVersionUID = 1L;

        public PeticionInvalidaException(String mensaje) {
            super(mensaje);
        }
    }

    private AnalizadorHTTP() {
    }

    /**
     * Analiza una petición completa.
     *
     * @param in flujo del socket
     * @return la petición, o null si el cliente cerró sin enviar nada
     * @throws IOException               error de red o timeout
     * @throws PeticionInvalidaException formato inválido
     */
    public static PeticionHTTP analizar(BufferedInputStream in)
            throws IOException, PeticionInvalidaException {
        byte[] bloque = leerEncabezados(in);
        if (bloque == null) {
            return null;
        }
        String texto = new String(bloque, StandardCharsets.ISO_8859_1);
        String[] lineas = texto.split("\r\n");
        if (lineas.length == 0 || lineas[0].isEmpty()) {
            throw new PeticionInvalidaException("Línea de petición vacía");
        }

        String[] partes = lineas[0].split(" ");
        if (partes.length != 3 || !partes[2].startsWith("HTTP/")) {
            throw new PeticionInvalidaException("Línea de petición inválida");
        }
        String metodo = partes[0];
        String ruta = decodificarRuta(partes[1]);
        String version = partes[2];

        Map<String, String> encabezados = new LinkedHashMap<>();
        for (int i = 1; i < lineas.length; i++) {
            String linea = lineas[i];
            if (linea.isEmpty()) {
                continue;
            }
            int dosPuntos = linea.indexOf(':');
            if (dosPuntos <= 0) {
                throw new PeticionInvalidaException("Encabezado inválido: " + linea);
            }
            encabezados.put(linea.substring(0, dosPuntos).trim(),
                    linea.substring(dosPuntos + 1).trim());
        }

        int longitud = 0;
        String cl = null;
        for (Map.Entry<String, String> e : encabezados.entrySet()) {
            if (e.getKey().equalsIgnoreCase("Content-Length")) {
                cl = e.getValue();
            }
        }
        if (cl != null) {
            try {
                longitud = Integer.parseInt(cl);
            } catch (NumberFormatException ex) {
                throw new PeticionInvalidaException("Content-Length no numérico");
            }
            if (longitud < 0 || longitud > MAX_CUERPO) {
                throw new PeticionInvalidaException("Content-Length fuera de rango");
            }
        }

        byte[] cuerpo = new byte[longitud];
        int leidos = 0;
        while (leidos < longitud) {
            int n = in.read(cuerpo, leidos, longitud - leidos);
            if (n == -1) {
                throw new PeticionInvalidaException("Cuerpo incompleto");
            }
            leidos += n;
        }
        return new PeticionHTTP(metodo, ruta, version, encabezados, cuerpo);
    }

    /** Lee byte a byte hasta \r\n\r\n. Devuelve null si hay EOF sin datos. */
    private static byte[] leerEncabezados(BufferedInputStream in)
            throws IOException, PeticionInvalidaException {
        ByteArrayOutputStream acumulado = new ByteArrayOutputStream(512);
        int estado = 0; // cuántos bytes del patrón \r\n\r\n se han visto
        int total = 0;
        while (true) {
            int b = in.read();
            if (b == -1) {
                if (total == 0) {
                    return null;
                }
                throw new PeticionInvalidaException("Encabezados incompletos");
            }
            acumulado.write(b);
            total++;
            if (total > MAX_ENCABEZADOS) {
                throw new PeticionInvalidaException("Encabezados demasiado largos");
            }
            if ((estado == 0 || estado == 2) && b == '\r') {
                estado++;
            } else if ((estado == 1 || estado == 3) && b == '\n') {
                estado++;
            } else {
                estado = (b == '\r') ? 1 : 0;
            }
            if (estado == 4) {
                return acumulado.toByteArray();
            }
        }
    }

    private static String decodificarRuta(String cruda) throws PeticionInvalidaException {
        String ruta = cruda;
        int i = ruta.indexOf('#');
        if (i >= 0) {
            ruta = ruta.substring(0, i);
        }
        i = ruta.indexOf('?');
        if (i >= 0) {
            ruta = ruta.substring(0, i);
        }
        try {
            ruta = URLDecoder.decode(ruta.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new PeticionInvalidaException("Ruta mal codificada");
        }
        if (!ruta.startsWith("/")) {
            throw new PeticionInvalidaException("La ruta debe iniciar con /");
        }
        return ruta;
    }
}
