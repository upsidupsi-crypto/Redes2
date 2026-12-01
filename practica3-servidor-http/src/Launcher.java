/**
 * Punto de entrada. No extiende Application para que IntelliJ pueda ejecutarlo
 * con Play sin el error "JavaFX runtime components are missing".
 */
public class Launcher {
    public static void main(String[] args) {
        VistaServidor.main(args);
    }
}
