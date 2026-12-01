/**
 * Callbacks del servidor hacia la vista. Desacopla la red de JavaFX:
 * las implementaciones deben ser seguras ante llamadas desde cualquier hilo.
 */
public interface EscuchaServidor {

    /** Se invoca al terminar de atender cada petición. */
    void peticionAtendida(String hora, String hilo, String ipCliente,
                          String metodo, String ruta, int codigo, String mime);

    /** Se invoca cuando cambia el número de clientes concurrentes. */
    void clientesActivosCambiados(int activos, int maximo);

    /** Se invoca cuando el servidor inicia o se detiene. */
    void estadoCambiado(boolean activo);

    /** Mensajes informativos o de error del servidor. */
    void mensaje(String texto);
}
