import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.Semaphore;

/**
 * CRUD de recursos en disco. Un semáforo binario justo garantiza exclusión
 * mutua entre lecturas, escrituras y eliminaciones.
 */
public class GestorRecursos {

    /** Semáforo binario: exclusión mutua en disco. */
    private final Semaphore mutexDisco = new Semaphore(1, true);
    private final Path raiz;

    /**
     * @param raiz directorio raíz de los recursos (www)
     * @throws IOException si no se puede crear la carpeta uploads
     */
    public GestorRecursos(Path raiz) throws IOException {
        this.raiz = raiz.toAbsolutePath().normalize();
        Files.createDirectories(this.raiz.resolve("uploads"));
    }

    public Path getRaiz() {
        return raiz;
    }

    /**
     * Busca la carpeta www según el directorio de trabajo (IDE o terminal).
     */
    public static Path localizarRaizWeb() {
        Path[] candidatos = {Paths.get("www"), Paths.get("practica3-servidor-http", "www")};
        for (Path c : candidatos) {
            if (Files.isDirectory(c) && Files.exists(c.resolve("index.html"))) {
                return c;
            }
        }
        return Paths.get("www");
    }

    /**
     * Resuelve una ruta de petición contra la raíz, rechazando path traversal.
     *
     * @throws SecurityException si la ruta escapa de la raíz
     */
    public Path resolver(String ruta) {
        if (ruta == null || !ruta.startsWith("/")) {
            throw new IllegalArgumentException("Ruta inválida");
        }
        String limpia = ruta.replace('\\', '/');
        for (String segmento : limpia.split("/")) {
            if (segmento.equals("..")) {
                throw new SecurityException("Path traversal rechazado");
            }
        }
        if (limpia.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Ruta inválida");
        }
        Path destino = raiz.resolve(limpia.substring(1)).normalize();
        if (!destino.startsWith(raiz)) {
            throw new SecurityException("Path traversal rechazado");
        }
        return destino;
    }

    /** @return bytes del recurso, o null si no existe o es un directorio */
    public byte[] leer(String ruta) throws IOException {
        Path p = resolver(ruta);
        mutexDisco.acquireUninterruptibly();
        try {
            if (!Files.isRegularFile(p)) {
                return null;
            }
            return Files.readAllBytes(p);
        } finally {
            mutexDisco.release();
        }
    }

    /**
     * Crea o sobrescribe un recurso.
     *
     * @return true si fue creado, false si se sobrescribió
     */
    public boolean escribir(String ruta, byte[] datos) throws IOException {
        Path p = resolver(ruta);
        if (p.equals(raiz) || Files.isDirectory(p)) {
            throw new IllegalArgumentException("El destino es un directorio");
        }
        mutexDisco.acquireUninterruptibly();
        try {
            boolean creado = !Files.exists(p);
            Path padre = p.getParent();
            if (padre != null) {
                Files.createDirectories(padre);
            }
            Files.write(p, datos, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            return creado;
        } finally {
            mutexDisco.release();
        }
    }

    /** @return true si se eliminó, false si no existía */
    public boolean eliminar(String ruta) throws IOException {
        Path p = resolver(ruta);
        mutexDisco.acquireUninterruptibly();
        try {
            if (!Files.isRegularFile(p)) {
                return false;
            }
            return Files.deleteIfExists(p);
        } finally {
            mutexDisco.release();
        }
    }
}
