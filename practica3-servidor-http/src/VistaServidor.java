import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.util.function.Function;

/**
 * Panel de control JavaFX del servidor HTTP. Recibe eventos mediante
 * {@link EscuchaServidor}; toda actualización de la UI pasa por Platform.runLater.
 */
public class VistaServidor extends Application implements EscuchaServidor {

    private static final int MAX_FILAS = 1000;

    /** Fila de la tabla de registro. */
    public record FilaLog(String hora, String hilo, String ip, String metodo,
                          String ruta, String codigo, String mime) {
    }

    private ServidorHTTP servidor;

    private final TextField campoPuerto = new TextField("8080");
    private final Button botonIniciar = new Button("Iniciar Servidor");
    private final Button botonDetener = new Button("Detener Servidor");
    private final Button botonNavegador = new Button("Abrir en Navegador");
    private final Button botonLimpiar = new Button("Limpiar log");
    private final Label etiquetaEstado = new Label();
    private final Label etiquetaClientes = new Label("Clientes activos: 0 / 100");
    private final ProgressBar barraClientes = new ProgressBar(0);
    private final TableView<FilaLog> tabla = new TableView<>();
    private final TextArea areaMensajes = new TextArea();

    /** Punto de entrada de JavaFX, usado por {@link Launcher}. */
    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage escenario) {
        campoPuerto.setPrefWidth(80);
        botonDetener.setDisable(true);
        botonNavegador.setDisable(true);
        mostrarEstado(false);

        botonIniciar.setStyle("-fx-background-color:#2e7d32;-fx-text-fill:white;");
        botonDetener.setStyle("-fx-background-color:#c62828;-fx-text-fill:white;");

        Region espacio = new Region();
        HBox.setHgrow(espacio, Priority.ALWAYS);
        HBox superior = new HBox(10, new Label("Puerto:"), campoPuerto, botonIniciar,
                botonDetener, botonNavegador);
        superior.setAlignment(Pos.CENTER_LEFT);

        barraClientes.setPrefWidth(200);
        HBox indicadores = new HBox(20, etiquetaEstado, etiquetaClientes, barraClientes);
        indicadores.setAlignment(Pos.CENTER_LEFT);

        configurarTabla();

        areaMensajes.setEditable(false);
        areaMensajes.setPrefRowCount(4);

        HBox inferior = new HBox(10, new Label("Mensajes del servidor"), espacio, botonLimpiar);
        inferior.setAlignment(Pos.CENTER_LEFT);

        VBox.setVgrow(tabla, Priority.ALWAYS);
        VBox raiz = new VBox(10, superior, indicadores, tabla, inferior, areaMensajes);
        raiz.setPadding(new Insets(12));

        botonIniciar.setOnAction(e -> iniciarServidor());
        botonDetener.setOnAction(e -> detenerServidor());
        botonNavegador.setOnAction(e ->
                getHostServices().showDocument("http://localhost:" + campoPuerto.getText().trim()));
        botonLimpiar.setOnAction(e -> {
            tabla.getItems().clear();
            areaMensajes.clear();
        });

        escenario.setTitle("Monitor – Servidor HTTP Redes 2");
        escenario.setScene(new Scene(raiz, 950, 600));
        escenario.show();
    }

    @Override
    public void stop() {
        if (servidor != null && servidor.isActivo()) {
            servidor.detener();
        }
    }

    private void configurarTabla() {
        tabla.setPlaceholder(new Label("Sin peticiones registradas"));
        tabla.setEditable(false);
        agregarColumna("Hora", 80, FilaLog::hora);
        agregarColumna("Hilo", 140, FilaLog::hilo);
        agregarColumna("IP cliente", 120, FilaLog::ip);
        agregarColumna("Método", 80, FilaLog::metodo);
        agregarColumna("Ruta", 220, FilaLog::ruta);
        agregarColumna("Código", 70, FilaLog::codigo);
        agregarColumna("MIME", 200, FilaLog::mime);
    }

    private void agregarColumna(String titulo, double ancho, Function<FilaLog, String> extractor) {
        TableColumn<FilaLog, String> col = new TableColumn<>(titulo);
        col.setPrefWidth(ancho);
        col.setCellValueFactory(c -> new ReadOnlyStringWrapper(extractor.apply(c.getValue())));
        tabla.getColumns().add(col);
    }

    private void iniciarServidor() {
        int puerto;
        try {
            puerto = Integer.parseInt(campoPuerto.getText().trim());
            if (puerto < 1 || puerto > 65535) {
                throw new NumberFormatException();
            }
        } catch (NumberFormatException e) {
            alerta("Puerto inválido. Use un número entre 1 y 65535.");
            return;
        }
        try {
            ServidorHTTP nuevo = new ServidorHTTP(puerto,
                    new GestorRecursos(GestorRecursos.localizarRaizWeb()), this);
            nuevo.iniciar();
            servidor = nuevo;
        } catch (IOException e) {
            alerta("No se pudo iniciar el servidor (¿puerto en uso?): " + e.getMessage());
        }
    }

    private void detenerServidor() {
        ServidorHTTP actual = servidor;
        if (actual == null) {
            return;
        }
        botonDetener.setDisable(true);
        Thread t = new Thread(actual::detener, "Detener-Servidor");
        t.setDaemon(true);
        t.start();
    }

    private void alerta(String texto) {
        Alert a = new Alert(Alert.AlertType.ERROR, texto);
        a.setHeaderText(null);
        a.showAndWait();
    }

    private void mostrarEstado(boolean activo) {
        etiquetaEstado.setText(activo ? "● Activo" : "● Detenido");
        etiquetaEstado.setStyle("-fx-font-weight:bold;-fx-text-fill:" + (activo ? "#2e7d32" : "#c62828") + ";");
    }

    // ---- EscuchaServidor: siempre se salta al hilo de JavaFX ----

    @Override
    public void peticionAtendida(String hora, String hilo, String ipCliente,
                                 String metodo, String ruta, int codigo, String mime) {
        Platform.runLater(() -> {
            tabla.getItems().add(new FilaLog(hora, hilo, ipCliente, metodo, ruta,
                    String.valueOf(codigo), mime));
            if (tabla.getItems().size() > MAX_FILAS) {
                tabla.getItems().remove(0);
            }
            tabla.scrollTo(tabla.getItems().size() - 1);
        });
    }

    @Override
    public void clientesActivosCambiados(int activos, int maximo) {
        Platform.runLater(() -> {
            etiquetaClientes.setText("Clientes activos: " + activos + " / " + maximo);
            barraClientes.setProgress((double) activos / maximo);
        });
    }

    @Override
    public void estadoCambiado(boolean activo) {
        Platform.runLater(() -> {
            mostrarEstado(activo);
            botonIniciar.setDisable(activo);
            botonDetener.setDisable(!activo);
            botonNavegador.setDisable(!activo);
            campoPuerto.setDisable(activo);
        });
    }

    @Override
    public void mensaje(String texto) {
        Platform.runLater(() -> areaMensajes.appendText(texto + "\n"));
    }
}
