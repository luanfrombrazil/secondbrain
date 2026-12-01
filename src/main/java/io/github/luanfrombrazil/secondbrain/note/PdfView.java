package io.github.luanfrombrazil.secondbrain.note;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/** Shows the pages of a PDF, with zoom and export. Keeps the old pages until the new ones are ready. */
public final class PdfView extends BorderPane {

    private static final float DPI = 130;

    /**
     * PDFBox warns, once and harmlessly, when it cannot free file memory early. The warning
     * depends on how the program is started (Maven, an IDE, the installer), so it is muted here.
     * The logger is kept in a field because Java forgets loggers nobody holds.
     */
    private static final java.util.logging.Logger PDFBOX_MEMORY_WARNING =
            java.util.logging.Logger.getLogger("org.apache.pdfbox.io.IOUtils");

    static {
        PDFBOX_MEMORY_WARNING.setLevel(java.util.logging.Level.OFF);
    }
    private static final double MIN_ZOOM = 0.25;
    private static final double MAX_ZOOM = 3;
    private static final double ZOOM_STEP = 1.15;
    private static final double INITIAL_ZOOM = 0.7;

    private final VBox pages = new VBox(10);
    private final ScrollPane scroll = new ScrollPane(pages);
    private final HBox toolbar;
    private final Label zoomLabel = new Label();
    private final AtomicLong latestRequest = new AtomicLong();
    private double zoom = INITIAL_ZOOM;
    private final ToggleButton fitButton = new ToggleButton("Ajustar à largura");
    private boolean fitWidth = true;
    private Path current;

    public PdfView() {
        pages.setAlignment(Pos.TOP_CENTER);
        pages.setPadding(new Insets(12));
        scroll.setFitToWidth(true);
        scroll.addEventFilter(javafx.scene.input.ScrollEvent.SCROLL, e -> {
            if (e.isControlDown()) {
                setManualZoom(zoom * (e.getDeltaY() > 0 ? ZOOM_STEP : 1 / ZOOM_STEP));
                e.consume();
            }
        });

        Button out = smallButton(io.github.luanfrombrazil.secondbrain.ui.Icons.icon("minus", 14), "Diminuir");
        out.setOnAction(e -> setManualZoom(zoom / ZOOM_STEP));
        Button in = smallButton(io.github.luanfrombrazil.secondbrain.ui.Icons.icon("plus", 14), "Aumentar");
        in.setOnAction(e -> setManualZoom(zoom * ZOOM_STEP));
        fitButton.setSelected(true);
        fitButton.setGraphic(io.github.luanfrombrazil.secondbrain.ui.Icons.icon("maximize", 13));
        fitButton.setText(null);
        fitButton.setTooltip(new javafx.scene.control.Tooltip("Ajustar à largura"));
        fitButton.getStyleClass().add("icon-button");
        fitButton.setOnAction(e -> {
            fitWidth = fitButton.isSelected();
            fitToWidth();
        });
        scroll.viewportBoundsProperty().addListener((o, a, bounds) -> fitToWidth());
        Button save = new Button("Salvar PDF");
        save.getStyleClass().add("flat-button");
        save.setOnAction(e -> savePdf());
        zoomLabel.getStyleClass().add("zoom-label");
        javafx.scene.layout.Region divider = new javafx.scene.layout.Region();
        divider.getStyleClass().add("bar-divider");
        // As in the screens, the zoom floats over the paper at its top right.
        toolbar = new HBox(2, out, zoomLabel, in, fitButton, divider, save);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        toolbar.setPadding(new Insets(2, 4, 2, 4));
        toolbar.getStyleClass().add("floating-bar");
        toolbar.setMaxSize(javafx.scene.layout.Region.USE_PREF_SIZE, javafx.scene.layout.Region.USE_PREF_SIZE);
        pages.setPadding(new Insets(56, 24, 24, 24));
        pages.setSpacing(16);
        scroll.getStyleClass().add("pdf-scroll");
        javafx.scene.layout.StackPane layers = new javafx.scene.layout.StackPane(scroll, toolbar);
        javafx.scene.layout.StackPane.setAlignment(toolbar, Pos.TOP_RIGHT);
        javafx.scene.layout.StackPane.setMargin(toolbar, new Insets(12, 24, 0, 0));
        setCenter(layers);
        getStyleClass().add("pdf-view");
        updateZoomLabel();
    }

    private static Button smallButton(javafx.scene.Node graphic, String tip) {
        Button button = new Button();
        button.setGraphic(graphic);
        button.getStyleClass().add("icon-button");
        button.setTooltip(new javafx.scene.control.Tooltip(tip));
        button.setAccessibleText(tip);
        return button;
    }

    public void setToolbarVisible(boolean visible) {
        toolbar.setVisible(visible);
        toolbar.setManaged(visible);
    }

    /**
     * Shows the PDF page by page as each one is drawn, the first one at once: a long document no
     * longer stays blank until its last page is ready. A page already shown is replaced in place,
     * so a new compilation does not make the paper jump.
     */
    public void show(Path pdf) {
        current = pdf;
        long request = latestRequest.incrementAndGet();
        Thread.ofVirtual().start(() -> {
            try (PDDocument document = Loader.loadPDF(Files.readAllBytes(pdf))) {
                PDFRenderer renderer = new PDFRenderer(document);
                int count = document.getNumberOfPages();
                for (int i = 0; i < count && request == latestRequest.get(); i++) {
                    WritableImage image = toImage(renderer.renderImageWithDPI(i, DPI, ImageType.RGB));
                    int index = i;
                    boolean last = i == count - 1;
                    Platform.runLater(() -> {
                        if (request != latestRequest.get()) {
                            return;
                        }
                        double position = scroll.getVvalue();
                        ImageView view = pageView(image);
                        if (index < pages.getChildren().size()) {
                            pages.getChildren().set(index, view);
                        } else {
                            pages.getChildren().add(view);
                        }
                        if (last && pages.getChildren().size() > count) {
                            pages.getChildren().remove(count, pages.getChildren().size());
                        }
                        if (index == 0) {
                            fitToWidth();
                        } else {
                            view.setFitWidth(image.getWidth() * zoom);
                        }
                        scroll.setVvalue(position);
                        // The scroll pane would keep its old picture until the next scroll.
                        pages.requestLayout();
                        scroll.requestLayout();
                    });
                }
            } catch (IOException e) {
                // keeps showing the last good pages
            }
        });
    }

    private ImageView pageView(WritableImage image) {
        ImageView view = new ImageView(image);
        view.setPreserveRatio(true);
        view.setSmooth(true);
        view.setEffect(new javafx.scene.effect.DropShadow(18, Color.rgb(0, 0, 0, 0.45)));
        view.setFitWidth(image.getWidth() * zoom);
        return view;
    }

    /** The − and + buttons and Ctrl with the wheel leave the fit-to-width mode. */
    private void setManualZoom(double value) {
        fitWidth = false;
        fitButton.setSelected(false);
        setZoom(value);
    }

    /** In fit-to-width mode, the page fills the panel and follows it when the window is resized. */
    private void fitToWidth() {
        if (!fitWidth || pages.getChildren().isEmpty()) {
            return;
        }
        double available = scroll.getViewportBounds().getWidth() - pages.getPadding().getLeft()
                - pages.getPadding().getRight();
        double pageWidth = ((ImageView) pages.getChildren().getFirst()).getImage().getWidth();
        if (available > 0 && pageWidth > 0) {
            setZoom(available / pageWidth);
        }
    }

    private void setZoom(double value) {
        zoom = Math.clamp(value, MIN_ZOOM, MAX_ZOOM);
        pages.getChildren().forEach(node -> {
            ImageView view = (ImageView) node;
            view.setFitWidth(view.getImage().getWidth() * zoom);
        });
        updateZoomLabel();
    }

    private void updateZoomLabel() {
        zoomLabel.setText(String.format(Locale.ROOT, "%.0f%%", zoom * 100));
    }

    /** The compiled PDF only leaves the cache here (D-53). */
    private void savePdf() {
        if (current == null || !Files.exists(current)) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Salvar PDF");
        chooser.setInitialFileName(current.getFileName().toString());
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF", "*.pdf"));
        File target = chooser.showSaveDialog(getScene().getWindow());
        if (target != null) {
            try {
                Files.copy(current, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                zoomLabel.setText("Erro ao salvar");
            }
        }
    }

    private static List<WritableImage> render(Path pdf) throws IOException {
        List<WritableImage> images = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(Files.readAllBytes(pdf))) {
            PDFRenderer renderer = new PDFRenderer(document);
            for (int i = 0; i < document.getNumberOfPages(); i++) {
                images.add(toImage(renderer.renderImageWithDPI(i, DPI, ImageType.RGB)));
            }
        }
        return images;
    }

    private static WritableImage toImage(BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] pixels = source.getRGB(0, 0, width, height, null, 0, width);
        WritableImage image = new WritableImage(width, height);
        image.getPixelWriter().setPixels(0, 0, width, height, PixelFormat.getIntArgbInstance(), pixels, 0, width);
        return image;
    }
}
