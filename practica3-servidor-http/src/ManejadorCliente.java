import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Semaphore;
import java.util.function.IntSupplier;

/**
 * Runnable que atiende una conexión. El permiso del Semaphore(100) fue
 * adquirido por el aceptador; aquí se libera SIEMPRE en finally.
 */
public class ManejadorCliente implements Runnable {

    /** Tamaño de los buffers de entrada y salida: 8 KB. */
    public static final int TAM_BUFFER = 8192;
    /** Tiempo máximo de inactividad del socket: 10 s. */
    public static final int TIMEOUT_MS = 10_000;

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Socket socket;
    private final GestorRecursos gestor;
    private final Semaphore limite;
    private final EscuchaServidor escucha;
    private final IntSupplier contador;
    private final int maximo;

    public ManejadorCliente(Socket socket, GestorRecursos gestor, Semaphore limite,
                            EscuchaServidor escucha, IntSupplier contador, int maximo) {
        this.socket = socket;
        this.gestor = gestor;
        this.limite = limite;
        this.escucha = escucha;
        this.contador = contador;
        this.maximo = maximo;
    }

    @Override
    public void run() {
        try {
            atender();
        } finally {
            limite.release();
            try {
                escucha.clientesActivosCambiados(contador.getAsInt(), maximo);
            } catch (RuntimeException e) {
                // un fallo en la vista nunca debe afectar al servidor
            }
        }
    }

    private void atender() {
        String ip = socket.getInetAddress() == null ? "?" : socket.getInetAddress().getHostAddress();
        try (Socket s = socket;
             BufferedInputStream in = new BufferedInputStream(s.getInputStream(), TAM_BUFFER);
             OutputStream out = new BufferedOutputStream(s.getOutputStream(), TAM_BUFFER)) {
            s.setSoTimeout(TIMEOUT_MS);
            PeticionHTTP peticion;
            try {
                peticion = AnalizadorHTTP.analizar(in);
            } catch (AnalizadorHTTP.PeticionInvalidaException e) {
                RespuestaHTTP r = RespuestaHTTP.error(EstadoHTTP.BAD_REQUEST, e.getMessage());
                enviar(out, r);
                notificar(ip, "?", "?", r);
                return;
            }
            if (peticion == null) {
                return; // conexión vacía
            }
            RespuestaHTTP respuesta;
            try {
                respuesta = procesar(peticion);
            } catch (RuntimeException e) {
                respuesta = RespuestaHTTP.error(EstadoHTTP.INTERNAL_SERVER_ERROR, "Error interno");
            }
            enviar(out, respuesta);
            notificar(ip, peticion.getMetodoTexto(), peticion.getRuta(), respuesta);
        } catch (SocketTimeoutException e) {
            escucha.mensaje("Tiempo de espera agotado con " + ip);
        } catch (IOException e) {
            escucha.mensaje("Conexión con " + ip + " interrumpida: " + e.getMessage());
        }
    }

    private void enviar(OutputStream out, RespuestaHTTP r) throws IOException {
        out.write(r.aBytes());
        out.flush();
    }

    private void notificar(String ip, String metodo, String ruta, RespuestaHTTP r) {
        try {
            escucha.peticionAtendida(LocalTime.now().format(HORA), Thread.currentThread().getName(),
                    ip, metodo, ruta, r.getEstado().getCodigo(), r.getTipoContenido());
        } catch (RuntimeException e) {
            // ignorar fallos de la vista
        }
    }

    /** Aplica la semántica de cada método HTTP. */
    private RespuestaHTTP procesar(PeticionHTTP p) {
        try {
            String ruta = p.getRuta();
            switch (p.getMetodo()) {
                case GET: {
                    if (ruta.equals("/")) {
                        ruta = "/index.html";
                    }
                    byte[] datos = gestor.leer(ruta);
                    if (datos == null) {
                        return RespuestaHTTP.error(EstadoHTTP.NOT_FOUND, "Recurso no encontrado: " + ruta);
                    }
                    return RespuestaHTTP.ok(datos, TiposMIME.obtener(ruta));
                }
                case POST: {
                    if (!p.tieneCuerpo()) {
                        return RespuestaHTTP.error(EstadoHTTP.BAD_REQUEST, "El cuerpo está vacío");
                    }
                    gestor.escribir(ruta, p.getCuerpo());
                    return RespuestaHTTP.json(EstadoHTTP.CREATED,
                            "{\"mensaje\":\"Recurso creado\",\"ruta\":\"" + escaparJson(ruta) + "\"}");
                }
                case PUT: {
                    if (!p.tieneCuerpo()) {
                        return RespuestaHTTP.error(EstadoHTTP.BAD_REQUEST, "El cuerpo está vacío");
                    }
                    boolean creado = gestor.escribir(ruta, p.getCuerpo());
                    String msg = creado ? "Recurso creado" : "Recurso actualizado";
                    return RespuestaHTTP.json(creado ? EstadoHTTP.CREATED : EstadoHTTP.OK,
                            "{\"mensaje\":\"" + msg + "\",\"ruta\":\"" + escaparJson(ruta) + "\"}");
                }
                case DELETE: {
                    if (ruta.equals("/") || ruta.equals("/index.html") || ruta.equals("/estilos.css")) {
                        return RespuestaHTTP.error(EstadoHTTP.FORBIDDEN, "Recurso protegido");
                    }
                    if (gestor.eliminar(ruta)) {
                        return RespuestaHTTP.json(EstadoHTTP.OK,
                                "{\"mensaje\":\"Recurso eliminado\",\"ruta\":\"" + escaparJson(ruta) + "\"}");
                    }
                    return RespuestaHTTP.error(EstadoHTTP.NOT_FOUND, "Recurso no encontrado: " + ruta);
                }
                default:
                    return RespuestaHTTP.error(EstadoHTTP.METHOD_NOT_ALLOWED,
                            "Método no permitido: " + p.getMetodoTexto())
                            .agregarEncabezado("Allow", "GET, POST, PUT, DELETE");
            }
        } catch (SecurityException e) {
            return RespuestaHTTP.error(EstadoHTTP.FORBIDDEN, "Acceso denegado");
        } catch (IllegalArgumentException e) {
            return RespuestaHTTP.error(EstadoHTTP.BAD_REQUEST, "Petición inválida");
        } catch (IOException e) {
            return RespuestaHTTP.error(EstadoHTTP.INTERNAL_SERVER_ERROR, "Error de disco");
        }
    }

    private static String escaparJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
