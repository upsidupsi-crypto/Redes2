import javazoom.jl.decoder.JavaLayerException;
import javazoom.jl.player.Player;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;

public class ReproductorAudio {

    private static final int TAMANO_MARCA_ID3 = 4096;

    private final Object cerrojoEstado = new Object();
    private volatile boolean activo;
    private volatile boolean pausado;
    private volatile boolean detencionSolicitada;
    private volatile Player reproductorActual;
    private volatile int tramasDecodificadas;

    public void reproducirDesdeTuberia(InputStream entradaTuberia) throws IOException, JavaLayerException {
        BufferedInputStream flujo = new BufferedInputStream(entradaTuberia, TAMANO_MARCA_ID3);
        synchronized (cerrojoEstado) {
            if (detencionSolicitada) {
                flujo.close();
                return;
            }
            pausado = false;
            tramasDecodificadas = 0;
            activo = true;
        }
        Player reproductor = null;
        try {
            reproductor = new Player(flujo);
            reproductorActual = reproductor;
            boolean quedanTramas = true;
            while (quedanTramas && !detencionSolicitada) {
                synchronized (cerrojoEstado) {
                    while (pausado && !detencionSolicitada) {
                        cerrojoEstado.wait();
                    }
                }
                if (detencionSolicitada) {
                    break;
                }
                quedanTramas = reproductor.play(1);
                if (quedanTramas) {
                    tramasDecodificadas++;
                }
            }
        } catch (InterruptedException interrupcion) {
            Thread.currentThread().interrupt();
        } finally {
            synchronized (cerrojoEstado) {
                activo = false;
                pausado = false;
                reproductorActual = null;
            }
            if (reproductor != null) {
                reproductor.close();
            }
            try {
                flujo.close();
            } catch (IOException ignorada) {
            }
        }
    }

    public void prepararNuevaSesion() {
        synchronized (cerrojoEstado) {
            detencionSolicitada = false;
            pausado = false;
            tramasDecodificadas = 0;
        }
    }

    public void pausar() {
        synchronized (cerrojoEstado) {
            if (activo) {
                pausado = true;
            }
        }
    }

    public void reanudar() {
        synchronized (cerrojoEstado) {
            pausado = false;
            cerrojoEstado.notifyAll();
        }
    }

    public void detener() {
        Player p;
        synchronized (cerrojoEstado) {
            detencionSolicitada = true;
            pausado = false;
            p = reproductorActual;
            cerrojoEstado.notifyAll();
        }
        if (p != null) {
            p.close();
        }
    }

    public boolean estaActivo() {
        return activo;
    }

    public boolean estaPausado() {
        return pausado && activo;
    }

    public int obtenerTramasDecodificadas() {
        return tramasDecodificadas;
    }
}
