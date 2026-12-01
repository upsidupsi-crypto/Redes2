import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

public final class PeticionHTTP {

    private final MetodoHTTP metodo;
    private final String metodoTexto;
    private final String ruta;
    private final String version;
    private final Map<String, String> encabezados;
    private final byte[] cuerpo;

    public PeticionHTTP(String metodoTexto, String ruta, String version,
                        Map<String, String> encabezados, byte[] cuerpo) {
        this.metodoTexto = metodoTexto;
        this.metodo = MetodoHTTP.desde(metodoTexto);
        this.ruta = ruta;
        this.version = version;
        Map<String, String> copia = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        copia.putAll(encabezados);
        this.encabezados = Collections.unmodifiableMap(copia);
        this.cuerpo = cuerpo.clone();
    }

    public MetodoHTTP getMetodo() {
        return metodo;
    }

    public String getMetodoTexto() {
        return metodoTexto;
    }

    public String getRuta() {
        return ruta;
    }

    public String getVersion() {
        return version;
    }

    public Map<String, String> getEncabezados() {
        return encabezados;
    }

    public String getEncabezado(String nombre) {
        return encabezados.get(nombre);
    }

    public byte[] getCuerpo() {
        return cuerpo.clone();
    }

    public int getLongitudCuerpo() {
        return cuerpo.length;
    }

    public boolean tieneCuerpo() {
        return cuerpo.length > 0;
    }
}
