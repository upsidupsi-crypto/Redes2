import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Servidor HTTP sobre sockets TCP puros. Un hilo aceptador adquiere un permiso
 * del semáforo contador antes de aceptar; cada trabajador lo libera en finally.
 */
public class ServidorHTTP {

    /** Máximo de clientes concurrentes (también tamaño del pool). */
    public static final int MAX_CLIENTES = 100;
    /** Cola de conexiones pendientes del SO. */
    public static final int BACKLOG = 100;

    private final int puerto;
    private final GestorRecursos gestor;
    private final EscuchaServidor escucha;
    private final Semaphore limiteClientes = new Semaphore(MAX_CLIENTES, true);

    private volatile boolean activo;
    private volatile boolean aceptadorEsperando;
    private ServerSocket serverSocket;
    private ExecutorService pool;
    private Thread hiloAceptador;

    public ServidorHTTP(int puerto, GestorRecursos gestor, EscuchaServidor escucha) {
        this.puerto = puerto;
        this.gestor = gestor;
        this.escucha = escucha;
    }

    /**
     * Enlaza el puerto, crea el pool y arranca el hilo aceptador.
     *
     * @throws IOException si el puerto no está disponible
     */
    public synchronized void iniciar() throws IOException {
        if (activo) {
            return;
        }
        ServerSocket ss = new ServerSocket();
        try {
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress(puerto), BACKLOG);
        } catch (IOException e) {
            ss.close();
            throw e;
        }
        serverSocket = ss;

        AtomicInteger contador = new AtomicInteger(1);
        pool = Executors.newFixedThreadPool(MAX_CLIENTES, r -> {
            Thread t = new Thread(r, "HTTP-Trabajador-" + contador.getAndIncrement());
            t.setDaemon(true);
            return t;
        });

        activo = true;
        hiloAceptador = new Thread(this::bucleAceptacion, "HTTP-Aceptador");
        hiloAceptador.setDaemon(true);
        hiloAceptador.start();

        escucha.estadoCambiado(true);
        escucha.clientesActivosCambiados(0, MAX_CLIENTES);
        escucha.mensaje("Servidor escuchando en http://localhost:" + puerto
                + " (raíz: " + gestor.getRaiz() + ")");
    }

    private void bucleAceptacion() {
        while (activo) {
            try {
                limiteClientes.acquire();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            Socket socket;
            try {
                aceptadorEsperando = true;
                socket = serverSocket.accept();
            } catch (IOException e) {
                limiteClientes.release();
                if (!activo) {
                    break;
                }
                escucha.mensaje("Error aceptando conexión: " + e.getMessage());
                continue;
            } finally {
                aceptadorEsperando = false;
            }
            try {
                pool.execute(new ManejadorCliente(socket, gestor, limiteClientes, escucha,
                        this::getClientesActivos, MAX_CLIENTES));
                escucha.clientesActivosCambiados(getClientesActivos(), MAX_CLIENTES);
            } catch (RejectedExecutionException e) {
                limiteClientes.release();
                try {
                    socket.close();
                } catch (IOException ignorada) {
                    // sin acción
                }
            }
        }
    }

    /**
     * Cierra el ServerSocket y apaga el pool de forma ordenada.
     */
    public void detener() {
        ExecutorService poolLocal;
        ServerSocket ssLocal;
        Thread aceptadorLocal;
        synchronized (this) {
            if (!activo) {
                return;
            }
            activo = false;
            poolLocal = pool;
            ssLocal = serverSocket;
            aceptadorLocal = hiloAceptador;
        }
        try {
            ssLocal.close();
        } catch (IOException e) {
            escucha.mensaje("Error cerrando ServerSocket: " + e.getMessage());
        }
        aceptadorLocal.interrupt();
        poolLocal.shutdown();
        try {
            if (!poolLocal.awaitTermination(5, TimeUnit.SECONDS)) {
                poolLocal.shutdownNow();
            }
            aceptadorLocal.join(2000);
        } catch (InterruptedException e) {
            poolLocal.shutdownNow();
            Thread.currentThread().interrupt();
        }
        escucha.estadoCambiado(false);
        escucha.clientesActivosCambiados(getClientesActivos(), MAX_CLIENTES);
        escucha.mensaje("Servidor detenido");
    }

    public boolean isActivo() {
        return activo;
    }

    public int getPuerto() {
        return puerto;
    }

    /**
     * Clientes en atención = permisos usados, sin contar el permiso que
     * el aceptador retiene mientras espera en accept().
     */
    public int getClientesActivos() {
        int usados = MAX_CLIENTES - limiteClientes.availablePermits();
        if (aceptadorEsperando) {
            usados--;
        }
        return Math.max(0, usados);
    }
}
