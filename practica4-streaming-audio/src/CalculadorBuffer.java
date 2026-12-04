public final class CalculadorBuffer {

    public static final int SEGUNDOS_COLCHON_MINIMO = 2;
    public static final int BITRATE_ESTANDAR_KBPS = 128;

    private CalculadorBuffer() {
    }

    public static int bitrateEfectivo(int bitrateKbps) {
        return bitrateKbps > 0 ? bitrateKbps : BITRATE_ESTANDAR_KBPS;
    }

    public static int bytesPorSegundo(int bitrateKbps) {
        return (int) ((bitrateEfectivo(bitrateKbps) * 1000L) / 8L);
    }

    public static int calcularTamanoBufferBytes(int bitrateKbps, int segundosColchon) {
        int segundosEfectivos = Math.max(SEGUNDOS_COLCHON_MINIMO, segundosColchon);
        return bytesPorSegundo(bitrateKbps) * segundosEfectivos;
    }

    public static String clasificarCalidad(int bitrateKbps) {
        int br = bitrateEfectivo(bitrateKbps);
        if (br <= 64) {
            return "Baja";
        }
        if (br <= 96) {
            return "Aceptable";
        }
        if (br <= 128) {
            return "Estándar";
        }
        if (br <= 192) {
            return "Buena";
        }
        if (br <= 256) {
            return "Muy buena";
        }
        return "Máximo en MP3";
    }
}
