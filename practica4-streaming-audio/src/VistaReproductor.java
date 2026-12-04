import javafx.animation.AnimationTimer;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

public class VistaReproductor extends Application {

    private ClienteMultimedia cliente;
    private final ReproductorAudio reproductorAudio = new ReproductorAudio();
    private volatile SesionStreaming sesionActual;

    private List<MetadatosCancion> listaCompletaCanciones = new ArrayList<>();
    private ListView<MetadatosCancion> listaCanciones;
    private TextField txtBuscar;
    private Spinner<Integer> spnColchon;

    private Label lblEstado;
    private Label lblTitulo, lblArtista, lblAlbum, lblGenero, lblAnio, lblDuracion;
    private Label lblBitrate, lblCalidad, lblBufferCalculado;
    private Label lblEstadoTuberia, lblEstadoHilos;
    private ProgressBar barraBuffer;
    private Button btnPlayPause, btnStop, btnConectar;

    private static final double TAMANO_CARATULA = 56;
    private StackPane cajaCaratula;
    private ImageView imgCaratula;
    private Label lblCaratulaVacia;
    private Label lblBarraTitulo, lblBarraArtista;

    private Slider sliderTiempo;
    private Label lblTiempoActual, lblTiempoTotal;
    private Timeline temporizadorTiempo;
    private Timeline temporizadorBuffer;
    private long segundosTranscurridos = 0;
    private long duracionTotal = 0;
    private MetadatosCancion cancionActual;

    private Canvas canvasFondo;
    private AnimationTimer temporizadorAnimacion;
    private final double[] bandasEspectro = new double[20];
    private final Random aleatorio = new Random();
    private double faseOnda = 0;

    @Override
    public void start(Stage stage) {
        stage.setTitle("Reproductor Streaming MP3 – Práctica 4");

        StackPane raiz = new StackPane();
        canvasFondo = new Canvas(1050, 760);
        canvasFondo.widthProperty().bind(raiz.widthProperty());
        canvasFondo.heightProperty().bind(raiz.heightProperty());

        BorderPane layout = new BorderPane();
        layout.setPadding(new Insets(20));
        layout.setTop(construirBarraSuperior());
        layout.setCenter(construirPanelCentral());
        layout.setBottom(construirPanelInferior());

        raiz.getChildren().addAll(canvasFondo, layout);

        iniciarAnimacionFondo();
        iniciarContadorTiempo();
        iniciarMonitorBuffer();

        Scene scene = new Scene(raiz, 1050, 760);
        stage.setScene(scene);
        stage.setMinWidth(760);
        stage.setMinHeight(620);
        stage.setOnCloseRequest(e -> detenerTodo());
        stage.show();
    }

    private BorderPane construirBarraSuperior() {
        BorderPane barra = new BorderPane();
        barra.setPadding(new Insets(0, 0, 15, 0));

        Label titulo = new Label("Streaming de audio");
        titulo.setFont(Font.font("Segoe UI", FontWeight.BOLD, 21));
        titulo.setTextFill(Color.web("#2C3E50"));
        titulo.setStyle("-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.1), 5, 0, 0, 2);");

        HBox cajaConexion = new HBox(7);
        cajaConexion.setAlignment(Pos.CENTER_RIGHT);

        TextField txtHost = new TextField("localhost");
        txtHost.setPrefWidth(88);
        txtHost.setStyle(estiloCampoWii());

        TextField txtPuerto = new TextField("9876");
        txtPuerto.setPrefWidth(56);
        txtPuerto.setStyle(estiloCampoWii());

        spnColchon = new Spinner<>(CalculadorBuffer.SEGUNDOS_COLCHON_MINIMO, 10,
                CalculadorBuffer.SEGUNDOS_COLCHON_MINIMO);
        spnColchon.setPrefWidth(58);
        spnColchon.valueProperty().addListener((obs, viejo, nuevo) -> {
            MetadatosCancion sel = listaCanciones != null ? listaCanciones.getSelectionModel().getSelectedItem() : null;
            if (sel != null) {
                actualizarEtiquetaBufferCalculado(sel);
            }
        });

        btnConectar = new Button("Conectar");
        btnConectar.setStyle(estiloBotonWii("#00C6FF", "#0072FF", "#FFFFFF"));
        btnConectar.setOnAction(e -> conectarAlServidor(txtHost.getText().trim(), txtPuerto.getText().trim()));

        cajaConexion.getChildren().addAll(
                crearEtiquetaTexto("Host:"), txtHost,
                crearEtiquetaTexto("Puerto:"), txtPuerto,
                crearEtiquetaTexto("Colchón (s):"), spnColchon,
                btnConectar
        );

        barra.setLeft(titulo);
        barra.setRight(cajaConexion);
        return barra;
    }

    private HBox construirPanelCentral() {
        HBox panel = new HBox(20);
        panel.setAlignment(Pos.CENTER);

        VBox cajaLista = new VBox(10);

        txtBuscar = new TextField();
        txtBuscar.setPromptText("Buscar por nombre, artista o género...");
        txtBuscar.setStyle(estiloCampoWii());
        txtBuscar.textProperty().addListener((obs, viejo, nuevo) -> filtrarCanciones(nuevo));

        listaCanciones = new ListView<>();
        listaCanciones.setStyle("-fx-background-color: rgba(255, 255, 255, 0.9); " +
                "-fx-background-radius: 15; -fx-border-radius: 15; " +
                "-fx-border-color: #E2E8F0; -fx-border-width: 1.5; " +
                "-fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.05), 10, 0, 0, 4);");

        listaCanciones.setCellFactory(param -> new ListCell<>() {
            @Override
            protected void updateItem(MetadatosCancion item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setStyle("-fx-background-color: transparent;");
                } else {
                    setText(String.format("%s  —  %s  [%d kbps · %s]",
                            item.obtenerTitulo(), item.obtenerArtista(),
                            item.obtenerBitrateKbps(), item.obtenerCalidadAudio()));
                    setTextFill(Color.web("#2C3E50"));
                    setFont(Font.font("Segoe UI", 13.5));
                    setStyle("-fx-padding: 8; -fx-background-color: transparent;");
                }
            }
        });

        listaCanciones.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && listaCanciones.getSelectionModel().getSelectedItem() != null) {
                reproducirCancion(listaCanciones.getSelectionModel().getSelectedItem());
            }
        });

        listaCanciones.getSelectionModel().selectedItemProperty().addListener((obs, viejo, nuevo) -> actualizarPanelMetadatos(nuevo));

        VBox.setVgrow(listaCanciones, Priority.ALWAYS);
        cajaLista.getChildren().addAll(txtBuscar, listaCanciones);
        HBox.setHgrow(cajaLista, Priority.ALWAYS);

        VBox cajaMetadatos = new VBox(9);
        cajaMetadatos.setPrefWidth(305);
        cajaMetadatos.setMinWidth(285);
        cajaMetadatos.setPadding(new Insets(16));
        cajaMetadatos.setStyle("-fx-background-color: rgba(255, 255, 255, 0.92); " +
                "-fx-background-radius: 18; -fx-border-radius: 18; " +
                "-fx-border-color: #E2E8F0; -fx-border-width: 1.5; " +
                "-fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.06), 12, 0, 0, 5);");

        Label lblMetaTitulo = new Label("Información y tubería");
        lblMetaTitulo.setTextFill(Color.web("#0088FF"));
        lblMetaTitulo.setFont(Font.font("Segoe UI", FontWeight.BOLD, 17));

        lblTitulo = crearEtiquetaMetadato("Título: —");
        lblArtista = crearEtiquetaMetadato("Artista: —");
        lblAlbum = crearEtiquetaMetadato("Álbum: —");
        lblGenero = crearEtiquetaMetadato("Género: —");
        lblAnio = crearEtiquetaMetadato("Año: —");
        lblDuracion = crearEtiquetaMetadato("Duración: —");
        lblBitrate = crearEtiquetaMetadato("Bitrate: —");
        lblCalidad = crearEtiquetaMetadato("Calidad MP3: —");
        lblBufferCalculado = crearEtiquetaMetadato("Buffer tubería: —");

        barraBuffer = new ProgressBar(0);
        barraBuffer.setMaxWidth(Double.MAX_VALUE);
        barraBuffer.setPrefHeight(16);
        barraBuffer.setStyle("-fx-accent: #0072FF;");

        lblEstadoTuberia = crearEtiquetaMetadato("Nivel tubería: 0 / 0 B (0%)");
        lblEstadoHilos = crearEtiquetaMetadato("Hilos: Receptor inactivo · Reproductor inactivo");
        lblEstadoHilos.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 12));
        lblEstadoHilos.setTextFill(Color.web("#0F4C81"));

        cajaMetadatos.getChildren().addAll(
                lblMetaTitulo, lblTitulo, lblArtista, lblAlbum, lblGenero, lblAnio, lblDuracion,
                lblBitrate, lblCalidad, lblBufferCalculado, barraBuffer, lblEstadoTuberia, lblEstadoHilos
        );

        panel.getChildren().addAll(cajaLista, cajaMetadatos);
        return panel;
    }

    private VBox construirPanelInferior() {
        VBox contenedor = new VBox(10);
        contenedor.setPadding(new Insets(10, 0, 0, 0));
        contenedor.setAlignment(Pos.CENTER);

        lblEstado = new Label("Esperando conexión...");
        lblEstado.setFont(Font.font("Segoe UI", FontWeight.BOLD, 14));
        lblEstado.setTextFill(Color.web("#546E7A"));

        HBox cajaBarraTiempo = new HBox(12);
        cajaBarraTiempo.setAlignment(Pos.CENTER);
        cajaBarraTiempo.setPadding(new Insets(5, 20, 5, 20));

        lblTiempoActual = new Label("0:00");
        lblTiempoActual.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12));
        lblTiempoActual.setTextFill(Color.web("#546E7A"));

        sliderTiempo = new Slider(0, 100, 0);
        sliderTiempo.setDisable(true);
        HBox.setHgrow(sliderTiempo, Priority.ALWAYS);
        sliderTiempo.setStyle("-fx-control-inner-background: #E2E8F0; -fx-accent: #0072FF;");

        lblTiempoTotal = new Label("0:00");
        lblTiempoTotal.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12));
        lblTiempoTotal.setTextFill(Color.web("#546E7A"));

        cajaBarraTiempo.getChildren().addAll(lblTiempoActual, sliderTiempo, lblTiempoTotal);

        HBox controles = new HBox(15);
        controles.setAlignment(Pos.CENTER_RIGHT);

        btnPlayPause = new Button("▶  Play");
        btnPlayPause.setStyle(estiloBotonWii("#00C6FF", "#0072FF", "#FFFFFF"));
        btnPlayPause.setOnAction(e -> alternarPlayPausa());

        btnStop = new Button("⏹  Detener");
        btnStop.setStyle(estiloBotonWii("#FF5252", "#FF1744", "#FFFFFF"));
        btnStop.setOnAction(e -> detenerReproduccion());

        controles.getChildren().addAll(btnPlayPause, btnStop);

        cajaCaratula = new StackPane();
        cajaCaratula.setPrefSize(TAMANO_CARATULA, TAMANO_CARATULA);
        cajaCaratula.setMinSize(TAMANO_CARATULA, TAMANO_CARATULA);
        cajaCaratula.setMaxSize(TAMANO_CARATULA, TAMANO_CARATULA);
        cajaCaratula.setStyle("-fx-background-color: linear-gradient(to bottom right, #00C6FF, #0072FF); "
                + "-fx-background-radius: 10; -fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.18), 8, 0, 0, 3);");

        lblCaratulaVacia = new Label("♪");
        lblCaratulaVacia.setFont(Font.font("Segoe UI", FontWeight.BOLD, 24));
        lblCaratulaVacia.setTextFill(Color.WHITE);

        imgCaratula = new ImageView();
        imgCaratula.setFitWidth(TAMANO_CARATULA);
        imgCaratula.setFitHeight(TAMANO_CARATULA);
        imgCaratula.setPreserveRatio(false);
        imgCaratula.setSmooth(true);
        imgCaratula.setVisible(false);
        Rectangle recorteCaratula = new Rectangle(TAMANO_CARATULA, TAMANO_CARATULA);
        recorteCaratula.setArcWidth(20);
        recorteCaratula.setArcHeight(20);
        imgCaratula.setClip(recorteCaratula);

        cajaCaratula.getChildren().addAll(lblCaratulaVacia, imgCaratula);

        VBox cajaInfoCancion = new VBox(2);
        cajaInfoCancion.setMaxWidth(450);
        lblBarraTitulo = new Label("Sin reproducción");
        lblBarraTitulo.setFont(Font.font("Segoe UI", FontWeight.BOLD, 15));
        lblBarraTitulo.setTextFill(Color.web("#1E293B"));
        lblBarraArtista = new Label("—");
        lblBarraArtista.setFont(Font.font("Segoe UI", 12));
        lblBarraArtista.setTextFill(Color.web("#64748B"));
        cajaInfoCancion.getChildren().addAll(lblBarraTitulo, lblBarraArtista);
        HBox.setHgrow(cajaInfoCancion, Priority.ALWAYS);

        HBox barraReproduccion = new HBox(16);
        barraReproduccion.setAlignment(Pos.CENTER_LEFT);
        barraReproduccion.setPadding(new Insets(12, 18, 12, 18));
        barraReproduccion.setStyle("-fx-background-color: rgba(255, 255, 255, 0.92); " +
                "-fx-background-radius: 16; -fx-border-radius: 16; " +
                "-fx-border-color: #E2E8F0; -fx-border-width: 1.5; " +
                "-fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.08), 12, 0, 0, 4);");
        barraReproduccion.getChildren().addAll(cajaCaratula, cajaInfoCancion, controles);

        contenedor.getChildren().addAll(lblEstado, cajaBarraTiempo, barraReproduccion);
        return contenedor;
    }

    private void mostrarCaratula(MetadatosCancion cancion) {
        byte[] datos = cancion == null ? null : cancion.obtenerCaratula();
        boolean hayCaratula = datos != null && datos.length > 0;
        if (hayCaratula) {
            try {
                imgCaratula.setImage(new Image(new ByteArrayInputStream(datos)));
            } catch (IllegalArgumentException formatoInvalido) {
                hayCaratula = false;
                imgCaratula.setImage(null);
            }
        } else {
            imgCaratula.setImage(null);
        }
        imgCaratula.setVisible(hayCaratula);
        lblCaratulaVacia.setVisible(!hayCaratula);
    }

    private Label crearEtiquetaTexto(String texto) {
        Label l = new Label(texto);
        l.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13));
        l.setTextFill(Color.web("#4A5568"));
        return l;
    }

    private Label crearEtiquetaMetadato(String textoInicial) {
        Label l = new Label(textoInicial);
        l.setFont(Font.font("Segoe UI", 12.5));
        l.setTextFill(Color.web("#4A5568"));
        l.setWrapText(true);
        return l;
    }

    private String estiloCampoWii() {
        return "-fx-background-color: #FFFFFF; -fx-border-color: #CBD5E1; " +
                "-fx-border-radius: 12; -fx-background-radius: 12; " +
                "-fx-text-fill: #1E293B; -fx-font-family: 'Segoe UI'; -fx-padding: 8 12;";
    }

    private String estiloBotonWii(String colorGradiente1, String colorGradiente2, String colorTexto) {
        return String.format(
                "-fx-background-color: linear-gradient(to bottom, %s, %s); " +
                        "-fx-text-fill: %s; -fx-font-family: 'Segoe UI'; -fx-font-weight: bold; " +
                        "-fx-background-radius: 20; -fx-cursor: hand; -fx-padding: 7 16; " +
                        "-fx-effect: dropshadow(three-pass-box, rgba(0,0,0,0.12), 6, 0, 0, 3);",
                colorGradiente1, colorGradiente2, colorTexto
        );
    }

    private void conectarAlServidor(String host, String puertoStr) {
        try {
            int puerto = Integer.parseInt(puertoStr);
            lblEstado.setText("Cargando catálogo...");
            btnConectar.setDisable(true);

            Thread t = new Thread(() -> {
                try {
                    cliente = new ClienteMultimedia(host, puerto, 0.0);
                    listaCompletaCanciones = cliente.solicitarCatalogo();
                    listaCompletaCanciones.sort(comparadorPorAlbum());

                    Platform.runLater(() -> {
                        listaCanciones.getItems().setAll(listaCompletaCanciones);
                        lblEstado.setText("Conectado: " + listaCompletaCanciones.size() + " canciones listas para streaming");
                        btnConectar.setDisable(false);
                    });
                } catch (Exception ex) {
                    Platform.runLater(() -> {
                        mostrarError("Error de conexión", ex.getMessage());
                        lblEstado.setText("No se pudo establecer la conexión");
                        btnConectar.setDisable(false);
                    });
                }
            }, "cliente-catalogo");
            t.setDaemon(true);
            t.start();

        } catch (NumberFormatException ex) {
            mostrarError("Puerto inválido", "El puerto debe ser un número entero.");
        }
    }

    private Comparator<MetadatosCancion> comparadorPorAlbum() {
        Comparator<String> porTexto = String.CASE_INSENSITIVE_ORDER;
        return Comparator
                .comparing(MetadatosCancion::obtenerAlbum, porTexto)
                .thenComparingInt(MetadatosCancion::obtenerNumeroPista)
                .thenComparing(MetadatosCancion::obtenerTitulo, porTexto);
    }

    private void filtrarCanciones(String texto) {
        if (listaCompletaCanciones == null || listaCompletaCanciones.isEmpty()) return;
        if (texto == null || texto.isBlank()) {
            listaCanciones.getItems().setAll(listaCompletaCanciones);
            return;
        }

        String consulta = texto.toLowerCase().trim();
        List<MetadatosCancion> filtradas = listaCompletaCanciones.stream()
                .filter(c -> c.obtenerTitulo().toLowerCase().contains(consulta)
                        || c.obtenerArtista().toLowerCase().contains(consulta)
                        || c.obtenerGenero().toLowerCase().contains(consulta)
                        || c.obtenerAlbum().toLowerCase().contains(consulta))
                .collect(Collectors.toList());

        listaCanciones.getItems().setAll(filtradas);
    }

    private void alternarPlayPausa() {
        SesionStreaming actual = sesionActual;
        if (actual != null && actual.estaReproduciendo() && !actual.estaPausada()) {
            actual.pausar();
            btnPlayPause.setText("▶  Play");
            lblEstado.setText("En pausa (tubería en espera): " + (cancionActual != null ? cancionActual.obtenerTitulo() : ""));
            return;
        }
        if (actual != null && actual.estaPausada()) {
            actual.reanudar();
            btnPlayPause.setText("⏸  Pausa");
            lblEstado.setText("Reproduciendo en streaming: " + (cancionActual != null ? cancionActual.obtenerTitulo() : ""));
            return;
        }
        MetadatosCancion seleccionada = listaCanciones.getSelectionModel().getSelectedItem();
        if (seleccionada != null) {
            reproducirCancion(seleccionada);
        } else {
            lblEstado.setText("Selecciona una canción de la lista");
        }
    }

    private void reproducirCancion(MetadatosCancion seleccionada) {
        if (seleccionada == null || cliente == null) return;

        int segundosColchon = spnColchon.getValue();
        int tamBuffer = CalculadorBuffer.calcularTamanoBufferBytes(seleccionada.obtenerBitrateKbps(), segundosColchon);

        cancionActual = seleccionada;
        duracionTotal = seleccionada.obtenerDuracionSegundos();
        segundosTranscurridos = 0;

        actualizarPanelMetadatos(seleccionada);

        sliderTiempo.setMin(0);
        sliderTiempo.setMax(duracionTotal > 0 ? duracionTotal : 100);
        sliderTiempo.setValue(0);
        lblTiempoActual.setText("0:00");
        lblTiempoTotal.setText(seleccionada.obtenerDuracionFormateada());
        barraBuffer.setProgress(0);
        lblEstado.setText(String.format("Iniciando streaming (%d kbps · buffer %,d B)...",
                seleccionada.obtenerBitrateKbps(), tamBuffer));
        btnPlayPause.setText("⏸  Pausa");

        SesionStreaming anterior = sesionActual;
        Thread lanzador = new Thread(() -> {
            if (anterior != null) {
                anterior.detener();
            }
            try {
                SesionStreaming.EscuchaStreaming escucha = new SesionStreaming.EscuchaStreaming() {
                    @Override
                    public void alCambiarEstado(String estado) {
                        Platform.runLater(() -> lblEstado.setText(estado));
                    }

                    @Override
                    public void alIniciarReproduccion() {
                        Platform.runLater(() -> lblEstado.setText(String.format(
                                "Streaming activo: %s (%d kbps · %s · colchón %d s)",
                                seleccionada.obtenerTitulo(), seleccionada.obtenerBitrateKbps(),
                                seleccionada.obtenerCalidadAudio(), segundosColchon)));
                    }

                    @Override
                    public void alFinalizar(boolean cancelado) {
                        Platform.runLater(() -> {
                            if (!cancelado && sesionActual != null && sesionActual.obtenerCancion() == seleccionada) {
                                btnPlayPause.setText("▶  Play");
                                lblEstado.setText("Streaming finalizado: " + seleccionada.obtenerTitulo());
                            }
                        });
                    }

                    @Override
                    public void alOcurrirError(String mensaje) {
                        Platform.runLater(() -> {
                            mostrarError("Error de streaming", mensaje);
                            lblEstado.setText("Fallo en el streaming");
                            btnPlayPause.setText("▶  Play");
                        });
                    }
                };
                sesionActual = cliente.iniciarStreaming(seleccionada, segundosColchon, reproductorAudio, escucha);
            } catch (IOException ex) {
                Platform.runLater(() -> {
                    mostrarError("Error al iniciar tubería", ex.getMessage());
                    lblEstado.setText("No se pudo iniciar el streaming");
                    btnPlayPause.setText("▶  Play");
                });
            }
        }, "cliente-lanzador-stream");
        lanzador.setDaemon(true);
        lanzador.start();
    }

    private void detenerReproduccion() {
        SesionStreaming actual = sesionActual;
        sesionActual = null;
        if (actual != null) {
            Thread t = new Thread(actual::detener, "cliente-detener-stream");
            t.setDaemon(true);
            t.start();
        } else {
            reproductorAudio.detener();
        }
        segundosTranscurridos = 0;
        sliderTiempo.setValue(0);
        lblTiempoActual.setText("0:00");
        barraBuffer.setProgress(0);
        lblEstadoTuberia.setText("Nivel tubería: 0 / 0 B (0%)");
        lblEstadoHilos.setText("Hilos: Receptor inactivo · Reproductor inactivo");
        btnPlayPause.setText("▶  Play");
        lblEstado.setText("Streaming detenido");
    }

    private void actualizarPanelMetadatos(MetadatosCancion m) {
        if (m == null) {
            lblBarraTitulo.setText("Sin reproducción");
            lblBarraArtista.setText("—");
            mostrarCaratula(null);
            return;
        }
        lblTitulo.setText("Título: " + m.obtenerTitulo());
        lblArtista.setText("Artista: " + m.obtenerArtista());
        lblAlbum.setText("Álbum: " + m.obtenerAlbum());
        lblGenero.setText("Género: " + m.obtenerGenero());
        lblAnio.setText("Año: " + m.obtenerAnio());
        lblDuracion.setText("Duración: " + m.obtenerDuracionFormateada());
        lblBitrate.setText("Bitrate: " + m.obtenerBitrateKbps() + " kbps");
        lblCalidad.setText("Calidad MP3: " + m.obtenerCalidadAudio());
        actualizarEtiquetaBufferCalculado(m);

        lblBarraTitulo.setText(m.obtenerTitulo());
        lblBarraArtista.setText(m.obtenerArtista() + "  ·  " + m.obtenerAlbum());
        mostrarCaratula(m);
    }

    private void actualizarEtiquetaBufferCalculado(MetadatosCancion m) {
        int seg = spnColchon != null ? spnColchon.getValue() : CalculadorBuffer.SEGUNDOS_COLCHON_MINIMO;
        int bytes = CalculadorBuffer.calcularTamanoBufferBytes(m.obtenerBitrateKbps(), seg);
        lblBufferCalculado.setText(String.format("Buffer tubería (%d s): %,d B", seg, bytes));
    }

    private void iniciarContadorTiempo() {
        temporizadorTiempo = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            SesionStreaming actual = sesionActual;
            if (actual != null && actual.estaReproduciendo() && !actual.estaPausada()) {
                segundosTranscurridos++;
                if (duracionTotal > 0 && segundosTranscurridos <= duracionTotal) {
                    sliderTiempo.setValue(segundosTranscurridos);
                    lblTiempoActual.setText(formatearTiempo(segundosTranscurridos));
                }
            }
        }));
        temporizadorTiempo.setCycleCount(Timeline.INDEFINITE);
        temporizadorTiempo.play();
    }

    private void iniciarMonitorBuffer() {
        temporizadorBuffer = new Timeline(new KeyFrame(Duration.millis(150), e -> {
            SesionStreaming actual = sesionActual;
            if (actual == null) {
                return;
            }
            int cap = actual.obtenerTamanoBuffer();
            int enTuberia = actual.obtenerBytesEnTuberia();
            double frac = cap > 0 ? Math.min(1.0, (double) enTuberia / cap) : 0.0;
            barraBuffer.setProgress(frac);
            lblEstadoTuberia.setText(String.format("Nivel tubería: %,d / %,d B (%d%%) · %,d tramas",
                    enTuberia, cap, (int) Math.round(frac * 100), actual.obtenerTramasRecibidas()));

            String estRec = actual.estaRecibiendo() ? "recibiendo" : "completado";
            String estRep;
            if (actual.estaPausada()) {
                estRep = "en pausa";
            } else if (actual.estaReproduciendo()) {
                estRep = "reproduciendo";
            } else if (!actual.estaColchonListo()) {
                estRep = "esperando colchón";
            } else {
                estRep = "inactivo";
            }
            lblEstadoHilos.setText("Hilo 1 (receptor): " + estRec + "  ·  Hilo 2 (reproductor): " + estRep);
        }));
        temporizadorBuffer.setCycleCount(Timeline.INDEFINITE);
        temporizadorBuffer.play();
    }

    private String formatearTiempo(long segundos) {
        return String.format("%d:%02d", segundos / 60, segundos % 60);
    }

    private void iniciarAnimacionFondo() {
        temporizadorAnimacion = new AnimationTimer() {
            private long ultimoCambio = 0;

            @Override
            public void handle(long horaActual) {
                if (horaActual - ultimoCambio >= 35_000_000L) {
                    faseOnda += 0.03;
                    dibujarFondoWii();
                    ultimoCambio = horaActual;
                }
            }
        };
        temporizadorAnimacion.start();
    }

    private void dibujarFondoWii() {
        double w = canvasFondo.getWidth();
        double h = canvasFondo.getHeight();
        if (w <= 0 || h <= 0) return;

        GraphicsContext g = canvasFondo.getGraphicsContext2D();
        g.clearRect(0, 0, w, h);

        LinearGradient bg = new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#F4F7FB")), new Stop(1, Color.web("#E2E9F3")));
        g.setFill(bg);
        g.fillRect(0, 0, w, h);

        g.setFill(Color.rgb(0, 150, 255, 0.06));
        for (int i = 0; i < 3; i++) {
            double alturaBase = h * (0.65 + i * 0.1);
            g.beginPath();
            g.moveTo(0, alturaBase);
            for (double x = 0; x <= w; x += 20) {
                double y = alturaBase + Math.sin((x * 0.008) + faseOnda * (0.8 + i * 0.2)) * (15 + i * 5);
                g.lineTo(x, y);
            }
            g.lineTo(w, h);
            g.lineTo(0, h);
            g.closePath();
            g.fill();
        }

        SesionStreaming actual = sesionActual;
        boolean reproduciendo = actual != null && actual.estaReproduciendo() && !actual.estaPausada();
        double anchoBarra = w / bandasEspectro.length;

        for (int i = 0; i < bandasEspectro.length; i++) {
            if (reproduciendo) {
                bandasEspectro[i] = Math.min(1.0, Math.max(0.08, bandasEspectro[i] + (aleatorio.nextDouble() - 0.48)));
            } else {
                bandasEspectro[i] = Math.max(0.02, bandasEspectro[i] * 0.88);
            }

            double altoBarra = (h * 0.2) * bandasEspectro[i];
            double x = i * anchoBarra + 8;
            double y = h - altoBarra - 10;

            g.setFill(Color.rgb(0, 163, 224, 0.25));
            g.fillRoundRect(x, y, anchoBarra - 16, altoBarra, 12, 12);
        }
    }

    private void mostrarError(String tit, String msg) {
        Alert a = new Alert(Alert.AlertType.ERROR);
        a.setTitle(tit);
        a.setHeaderText(null);
        a.setContentText(msg);
        a.showAndWait();
    }

    private void detenerTodo() {
        if (temporizadorAnimacion != null) temporizadorAnimacion.stop();
        if (temporizadorTiempo != null) temporizadorTiempo.stop();
        if (temporizadorBuffer != null) temporizadorBuffer.stop();
        SesionStreaming actual = sesionActual;
        if (actual != null) {
            actual.detener();
        } else {
            reproductorAudio.detener();
        }
        Platform.exit();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
