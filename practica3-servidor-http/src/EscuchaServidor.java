public interface EscuchaServidor {

    void peticionAtendida(String hora, String hilo, String ipCliente,
                          String metodo, String ruta, int codigo, String mime);

    void clientesActivosCambiados(int activos, int maximo);

    void estadoCambiado(boolean activo);

    void mensaje(String texto);
}
