import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public class SesionStreaming {

    public interface EscuchaStreaming {
        void alCambiarEstado(String estado);

        void alIniciarReproduccion();

        void alFinalizar(boolean cancelado);

        void alOcurrirError(String mensaje);
    }

    private static final int INTENTOS_SOLICITUD = 3;
    private static final int TIMEOUT_PRIMER_PAQUETE_MS = 3000;
    private static final int TIMEOUT_INACTIVIDAD_MS = 60_000;
    private static final long ESPERA_CIERRE_HILOS_MS = 2000;

    private final InetAddress direccionServidor;
    private final int puertoServidor;
    private final double probabilidadPerdidaConfirmaciones;
    private final MetadatosCancion cancion;
    private final int segundosColchon;
    private final int tamanoBuffer;
    private final int umbralPrebuffer;
    private final ReproductorAudio reproductor;
    private final EscuchaStreaming escucha;

    private final Object cerrojoColchon = new Object();
    private final PipedInputStream tuberiaEntrada;
    private final PipedOutputStream tuberiaSalida;

    private Thread hiloReceptor;
    private Thread hiloReproductor;
    private volatile DatagramSocket socketActivo;
    private volatile ReceptorGoBackN receptorActivo;
    private volatile boolean cancelado;
    private volatile boolean colchonListo;
    private volatile boolean recepcionActiva;
    private volatile boolean recepcionFinalizada;
    private volatile boolean reproduccionActiva;
    private volatile long bytesRecibidos;
    private volatile int tramasRecibidas;
    private volatile IOException errorRecepcion;

    public SesionStreaming(InetAddress direccionServidor, int puertoServidor,
                           double probabilidadPerdidaConfirmaciones, MetadatosCancion cancion,
                           int segundosColchon, ReproductorAudio reproductor,
                           EscuchaStreaming escucha) throws IOException {
        this.direccionServidor = direccionServidor;
        this.puertoServidor = puertoServidor;
        this.probabilidadPerdidaConfirmaciones = probabilidadPerdidaConfirmaciones;
        this.cancion = cancion;
        this.segundosColchon = Math.max(CalculadorBuffer.SEGUNDOS_COLCHON_MINIMO, segundosColchon);
        this.tamanoBuffer = CalculadorBuffer.calcularTamanoBufferBytes(cancion.obtenerBitrateKbps(), this.segundosColchon);
        long tamArchivo = cancion.obtenerTamanoArchivo();
        this.umbralPrebuffer = tamArchivo > 0 && tamArchivo < tamanoBuffer ? (int) tamArchivo : tamanoBuffer;
        this.reproductor = reproductor;
        this.escucha = escucha;
        this.tuberiaEntrada = new PipedInputStream(tamanoBuffer);
        this.tuberiaSalida = new PipedOutputStream(tuberiaEntrada);
    }

    public void iniciar() {
        reproductor.prepararNuevaSesion();
        recepcionActiva = true;
        notificarEstado("Llenando colchón de " + segundosColchon + " s (" + tamanoBuffer + " B)...");

        hiloReceptor = new Thread(this::ejecutarHiloReceptor, "cliente-receptor-tuberia");
        hiloReceptor.setDaemon(true);

        hiloReproductor = new Thread(this::ejecutarHiloReproductor, "cliente-reproductor-tuberia");
        hiloReproductor.setDaemon(true);

        hiloReceptor.start();
        hiloReproductor.start();
    }

    private void ejecutarHiloReceptor() {
        byte[] cargaSolicitud = ByteBuffer.allocate(Integer.BYTES).putInt(cancion.obtenerId()).array();
        Trama solicitud = new Trama(TipoPaquete.SOLICITUD_ARCHIVO, 0, 0, cargaSolicitud);
        ReceptorGoBackN.ObservadorFlujo observador = new ReceptorGoBackN.ObservadorFlujo() {
            @Override
            public void antesDeEscribir(long bytesAcumulados, int bytesSiguientes) {
                if (!colchonListo && bytesAcumulados + bytesSiguientes >= umbralPrebuffer) {
                    marcarColchonListo();
                }
            }

            @Override
            public void despuesDeEscribir(long bytesAcumulados, int tramasAceptadas) {
                bytesRecibidos = bytesAcumulados;
                tramasRecibidas = tramasAceptadas;
                if (!colchonListo && bytesAcumulados >= umbralPrebuffer) {
                    marcarColchonListo();
                }
            }
        };

        try {
            SocketTimeoutException ultimoTimeout = null;
            boolean recibido = false;
            for (int intento = 1; intento <= INTENTOS_SOLICITUD && !cancelado; intento++) {
                try (DatagramSocket socket = new DatagramSocket()) {
                    socketActivo = socket;
                    byte[] bytesCrudos = solicitud.serializar();
                    socket.send(new DatagramPacket(bytesCrudos, bytesCrudos.length, direccionServidor, puertoServidor));
                    ReceptorGoBackN receptor = new ReceptorGoBackN(socket, TIMEOUT_PRIMER_PAQUETE_MS,
                            TIMEOUT_INACTIVIDAD_MS, probabilidadPerdidaConfirmaciones, TipoPaquete.DATOS);
                    receptorActivo = receptor;
                    receptor.recibir(tuberiaSalida, observador);
                    recibido = true;
                    break;
                } catch (SocketTimeoutException tiempoAgotado) {
                    ultimoTimeout = tiempoAgotado;
                } finally {
                    socketActivo = null;
                    receptorActivo = null;
                }
            }
            if (!recibido && !cancelado) {
                throw new IOException("El servidor no respondió", ultimoTimeout);
            }
        } catch (IOException fallo) {
            if (!cancelado) {
                errorRecepcion = fallo;
                notificarError("Error al recibir audio: " + fallo.getMessage());
            }
        } finally {
            recepcionActiva = false;
            recepcionFinalizada = true;
            marcarColchonListo();
            try {
                tuberiaSalida.flush();
            } catch (IOException ignorada) {
            }
            try {
                tuberiaSalida.close();
            } catch (IOException ignorada) {
            }
        }
    }

    private void ejecutarHiloReproductor() {
        try {
            synchronized (cerrojoColchon) {
                while (!colchonListo && !recepcionFinalizada && !cancelado) {
                    cerrojoColchon.wait();
                }
            }
            if (cancelado || (errorRecepcion != null && bytesRecibidos == 0)) {
                return;
            }
            reproduccionActiva = true;
            notificarInicioReproduccion();
            reproductor.reproducirDesdeTuberia(tuberiaEntrada);
        } catch (InterruptedException interrupcion) {
            Thread.currentThread().interrupt();
        } catch (Exception fallo) {
            if (!cancelado) {
                notificarError("Error al reproducir stream: " + fallo.getMessage());
            }
        } finally {
            reproduccionActiva = false;
            try {
                tuberiaEntrada.close();
            } catch (IOException ignorada) {
            }
            notificarFinalizado(cancelado);
        }
    }

    private void marcarColchonListo() {
        synchronized (cerrojoColchon) {
            if (!colchonListo) {
                colchonListo = true;
                cerrojoColchon.notifyAll();
            }
        }
    }

    public void pausar() {
        reproductor.pausar();
    }

    public void reanudar() {
        reproductor.reanudar();
    }

    public void detener() {
        cancelado = true;
        reproductor.detener();
        avisarCancelacionAlServidor();
        DatagramSocket s = socketActivo;
        if (s != null) {
            s.close();
        }
        marcarColchonListo();
        try {
            tuberiaEntrada.close();
        } catch (IOException ignorada) {
        }
        try {
            tuberiaSalida.close();
        } catch (IOException ignorada) {
        }
        esperarHilo(hiloReceptor);
        esperarHilo(hiloReproductor);
    }

    private void avisarCancelacionAlServidor() {
        DatagramSocket s = socketActivo;
        ReceptorGoBackN r = receptorActivo;
        if (s != null && r != null && r.obtenerDireccionPar() != null && r.obtenerPuertoPar() > 0) {
            try {
                byte[] msg = new Trama(TipoPaquete.ERROR, 0, 0,
                        "Cancelado".getBytes(StandardCharsets.UTF_8)).serializar();
                s.send(new DatagramPacket(msg, msg.length, r.obtenerDireccionPar(), r.obtenerPuertoPar()));
            } catch (IOException ignorada) {
            }
        }
    }

    private void esperarHilo(Thread hilo) {
        if (hilo != null && hilo != Thread.currentThread()) {
            try {
                hilo.join(ESPERA_CIERRE_HILOS_MS);
            } catch (InterruptedException interrupcion) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public int obtenerTamanoBuffer() {
        return tamanoBuffer;
    }

    public int obtenerSegundosColchon() {
        return segundosColchon;
    }

    public int obtenerBytesEnTuberia() {
        try {
            return Math.min(tamanoBuffer, tuberiaEntrada.available());
        } catch (IOException e) {
            return 0;
        }
    }

    public long obtenerBytesRecibidos() {
        return bytesRecibidos;
    }

    public int obtenerTramasRecibidas() {
        return tramasRecibidas;
    }

    public boolean estaRecibiendo() {
        return recepcionActiva;
    }

    public boolean estaColchonListo() {
        return colchonListo;
    }

    public boolean estaReproduciendo() {
        return reproduccionActiva && reproductor.estaActivo();
    }

    public boolean estaPausada() {
        return reproductor.estaPausado();
    }

    public boolean estaActiva() {
        return recepcionActiva || reproduccionActiva;
    }

    public MetadatosCancion obtenerCancion() {
        return cancion;
    }

    private void notificarEstado(String estado) {
        if (escucha != null) {
            escucha.alCambiarEstado(estado);
        }
    }

    private void notificarInicioReproduccion() {
        if (escucha != null) {
            escucha.alIniciarReproduccion();
        }
    }

    private void notificarFinalizado(boolean fueCancelado) {
        if (escucha != null) {
            escucha.alFinalizar(fueCancelado);
        }
    }

    private void notificarError(String mensaje) {
        if (escucha != null) {
            escucha.alOcurrirError(mensaje);
        }
    }
}
