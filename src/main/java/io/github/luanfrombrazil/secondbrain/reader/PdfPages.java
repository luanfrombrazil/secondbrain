package io.github.luanfrombrazil.secondbrain.reader;

import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * A PDF in the reader: its pages as sheets of paper, one, two side by side, or all in a
 * column. Pages are drawn in the background and only the ones near the reading are kept.
 */
final class PdfPages implements Pages {

    private static final int KEPT = 12;
    private static final float DPI = 144;

    private final PDDocument document;
    private final PDFRenderer renderer;
    private final int count;
    private final List<Place> outline = new ArrayList<>();
    private final StackPane root = new StackPane();
    private final HBox spread = new HBox(24);
    private final VBox column = new VBox(24);
    private final ScrollPane scroll = new ScrollPane(column);
    private final List<StackPane> sheets = new ArrayList<>();
    private final Map<Integer, Image> images = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Image> eldest) {
            return size() > KEPT;
        }
    };
    private final java.util.Set<Integer> drawing = new java.util.HashSet<>();
    private final Map<Integer, List<Consumer<Image>>> waiting = new java.util.HashMap<>();
    private final ExecutorService painter = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "reader-pdf");
        thread.setDaemon(true);
        return thread;
    });
    private final List<Runnable> listeners = new ArrayList<>();
    private ReaderSettings settings = ReaderSettings.DEFAULT;
    /** The page shown, from 0. */
    private int page;
    /** Wider than tall: slides, never two side by side, and with the presenter mode. */
    private final boolean slides;
    private boolean presenting;

    /** The layers over the pages on screen, where the text is selected and the marks are drawn. */
    private final List<PdfTextLayer> layers = new ArrayList<>();
    private final Map<Integer, PdfText.Page> texts = new java.util.HashMap<>();
    private final Map<Integer, List<Consumer<PdfText.Page>>> textWaiting = new java.util.HashMap<>();
    private List<Mark> marks = List.of();
    private Consumer<SelectionLayer.Selected> onSelect = s -> {
    };

    private final PdfTextLayer.Source textSource = new PdfTextLayer.Source() {
        @Override
        public void text(int index, Consumer<PdfText.Page> then) {
            PdfText.Page ready = texts.get(index);
            if (ready != null) {
                then.accept(ready);
                return;
            }
            List<Consumer<PdfText.Page>> callers = textWaiting.get(index);
            if (callers != null) {
                callers.add(then);
                return;
            }
            textWaiting.put(index, new ArrayList<>(List.of(then)));
            // The text is read on the thread that draws the pages: PDFBox reads one thing at a time.
            painter.submit(() -> {
                PdfText.Page read;
                try {
                    read = PdfText.read(document, index);
                } catch (IOException | RuntimeException e) {
                    read = PdfText.Page.EMPTY;
                }
                PdfText.Page page = read;
                Platform.runLater(() -> {
                    texts.put(index, page);
                    List<Consumer<PdfText.Page>> waiting = textWaiting.remove(index);
                    if (waiting != null) {
                        waiting.forEach(caller -> caller.accept(page));
                    }
                });
            });
        }

        @Override
        public List<Mark> marks() {
            return marks;
        }

        @Override
        public void selecting(PdfTextLayer layer) {
            layers.stream().filter(other -> other != layer).forEach(PdfTextLayer::clearSelection);
        }

        @Override
        public void selected(PdfTextLayer layer, SelectionLayer.Selected selection) {
            onSelect.accept(selection);
        }
    };

    @Override
    public void setMarks(List<Mark> value) {
        marks = List.copyOf(value);
        layers.forEach(PdfTextLayer::drawMarks);
    }

    @Override
    public void onSelect(Consumer<SelectionLayer.Selected> listener) {
        onSelect = listener;
    }

    PdfPages(Path file) throws IOException {
        document = Loader.loadPDF(file.toFile());
        renderer = new PDFRenderer(document);
        count = Math.max(1, document.getNumberOfPages());
        if (document.getDocumentCatalog().getDocumentOutline() != null) {
            readOutline(document.getDocumentCatalog().getDocumentOutline(), 0);
        }
        PDPage first = document.getPage(0);
        slides = ratio(first) < 1 / 1.15;
        spread.setAlignment(Pos.CENTER);
        spread.setMinWidth(0);
        root.setMinWidth(0);
        column.setAlignment(Pos.TOP_CENTER);
        column.setPadding(new Insets(32, 0, 120, 0));
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("reader-scroll");
        scroll.vvalueProperty().addListener((o, a, b) -> {
            if (scrolling()) {
                page = pageAtScroll();
                drawAround(page);
                fire();
            }
        });
        root.heightProperty().addListener((o, a, b) -> {
            if (!scrolling()) {
                show();
            }
        });
        root.widthProperty().addListener((o, a, b) -> {
            if (!scrolling()) {
                show();
            }
        });
    }

    /**
     * Height over width of the page as PDFBox draws it: its crop box, turned by the page's
     * rotation. A page turned on its side would otherwise be squeezed into the wrong shape.
     */
    static double ratio(PDPage page) {
        var box = page.getCropBox();
        double width = Math.max(1, box.getWidth());
        double height = Math.max(1, box.getHeight());
        int rotation = ((page.getRotation() % 360) + 360) % 360;
        return rotation == 90 || rotation == 270 ? width / height : height / width;
    }

    private void readOutline(PDOutlineNode node, int depth) {
        for (PDOutlineItem item : node.children()) {
            try {
                PDPage target = item.findDestinationPage(document);
                int index = target == null ? -1 : document.getPages().indexOf(target);
                if (index < 0 && item.getDestination() instanceof PDPageDestination destination) {
                    index = destination.retrievePageNumber();
                }
                if (index >= 0) {
                    outline.add(new Place(String.valueOf(item.getTitle()).strip(), depth, String.valueOf(index + 1),
                            Mark.at(index, 0, 0)));
                }
            } catch (IOException ignored) {
                // an outline entry without a page is left out
            }
            if (depth < 2) {
                readOutline(item, depth + 1);
            }
        }
    }

    @Override
    public Node node() {
        return root;
    }

    @Override
    public void apply(ReaderSettings value) {
        settings = value;
        if (scrolling()) {
            buildColumn();
            root.getChildren().setAll(scroll);
            int at = page;
            Platform.runLater(() -> scrollToPage(at));
        } else {
            root.getChildren().setAll(spread);
            show();
        }
        fire();
    }

    private void buildColumn() {
        sheets.clear();
        layers.clear();
        column.getChildren().clear();
        double room = node().getLayoutBounds().getWidth() > 0 ? node().getLayoutBounds().getWidth() : 1100;
        double width = Math.max(320, settings.margins().columnFor(room - 64));
        for (int i = 0; i < count; i++) {
            PDPage pdfPage = document.getPage(i);
            double ratio = ratio(pdfPage);
            StackPane sheet = sheet(width, width * ratio, i);
            sheets.add(sheet);
            column.getChildren().add(sheet);
        }
        drawAround(page);
    }

    /** The sheet already shows its page: the picture sits over the paper, under the text layer. */
    private static boolean hasPicture(StackPane sheet) {
        return sheet.getChildren().stream().anyMatch(ImageView.class::isInstance);
    }

    /** A sheet of paper; with a page index, the layer to select and mark its text goes on top. */
    private StackPane sheet(double width, double height, int index) {
        Rectangle paper = new Rectangle(width, height, Color.web("#fbfaf7"));
        StackPane sheet = new StackPane(paper);
        if (index >= 0) {
            PdfTextLayer layer = new PdfTextLayer(index, textSource);
            layers.add(layer);
            sheet.getChildren().add(layer);
        }
        sheet.setEffect(new DropShadow(18, 0, 6, Color.rgb(0, 0, 0, 0.45)));
        sheet.setMinSize(width, height);
        sheet.setMaxSize(width, height);
        return sheet;
    }

    /** One or two pages, as big as the window allows. */
    private void show() {
        if (scrolling()) {
            return;
        }
        if (presenting) {
            showPresenter();
            return;
        }
        boolean wasShowing = root.getChildren().contains(spread) && !spread.getChildren().isEmpty();
        root.getChildren().setAll(spread);
        boolean two = !slides && settings.mode() == ReaderSettings.Mode.DOUBLE;
        double height = Math.max(200, root.getHeight() - 64);
        // The margins narrow the page; a page taller than the window is limited by its height instead.
        double width = Math.max(200, settings.margins().columnFor((root.getWidth() - 160) / (two ? 2 : 1)));
        long request = ++shown;
        layers.clear();
        List<StackPane> next = new ArrayList<>();
        int[] missing = {0};
        for (int i = page; i < Math.min(count, page + (two ? 2 : 1)); i++) {
            PDPage pdfPage = document.getPage(i);
            double ratio = ratio(pdfPage);
            double h = Math.min(height, width * ratio);
            StackPane sheet = sheet(h / ratio, h, i);
            int index = i;
            Image image = images.get(index);
            if (image != null) {
                sheet.getChildren().add(1, view(image, h / ratio, h));
            } else {
                missing[0]++;
                draw(index, done -> {
                    if (request != shown || hasPicture(sheet)) {
                        return;
                    }
                    sheet.getChildren().add(1, view(done, h / ratio, h));
                    if (--missing[0] == 0 && !spread.getChildren().equals(next)) {
                        spread.getChildren().setAll(next);
                    }
                    spread.requestLayout();
                });
            }
            next.add(sheet);
        }
        // The pages on screen stay until the new ones are drawn, so moving through the book does
        // not flash empty paper; the first opening, or a page that takes long, shows the sheets at once.
        if (missing[0] == 0 || !wasShowing) {
            spread.getChildren().setAll(next);
        } else {
            javafx.animation.PauseTransition late = new javafx.animation.PauseTransition(javafx.util.Duration.millis(350));
            late.setOnFinished(e -> {
                if (request == shown && !spread.getChildren().equals(next)) {
                    spread.getChildren().setAll(next);
                }
            });
            late.play();
        }
        drawAround(page);
    }

    /** Counts the pages asked for; a page drawn for an older request is not put on screen. */
    private long shown;

    private boolean scrolling() {
        return !presenting && settings.mode() == ReaderSettings.Mode.SCROLL;
    }

    @Override
    public boolean canPresent() {
        return slides;
    }

    @Override
    public boolean presenting() {
        return presenting;
    }

    @Override
    public void setPresenting(boolean on) {
        presenting = on;
        apply(settings);
    }

    /** The slide big at the left; at the right the next one, small, and the notes of the slide under it. */
    private void showPresenter() {
        double gap = 24;
        double rightWidth = Math.max(180, root.getWidth() * 0.26);
        double height = Math.max(200, root.getHeight() - 64);
        double leftWidth = Math.max(240, root.getWidth() - rightWidth - gap - 96);
        StackPane current = slideSheet(page, leftWidth, height);
        VBox side = new VBox(16);
        side.setPrefWidth(rightWidth);
        side.setMaxWidth(rightWidth);
        if (page + 1 < count) {
            side.getChildren().add(slideSheet(page + 1, rightWidth, height / 3));
        }
        VBox notes = new VBox(10);
        notes.getStyleClass().add("presenter-notes");
        for (String note : notes(page)) {
            javafx.scene.control.Label label = new javafx.scene.control.Label(note);
            label.setWrapText(true);
            label.getStyleClass().add("presenter-note");
            notes.getChildren().add(label);
        }
        ScrollPane notesScroll = new ScrollPane(notes);
        notesScroll.setFitToWidth(true);
        notesScroll.getStyleClass().add("reader-scroll");
        VBox.setVgrow(notesScroll, javafx.scene.layout.Priority.ALWAYS);
        side.getChildren().add(notesScroll);
        HBox stage = new HBox(gap, current, side);
        stage.setAlignment(Pos.CENTER);
        stage.setPadding(new Insets(32, 48, 32, 48));
        root.getChildren().setAll(stage);
        drawAround(page);
    }

    /** One page fitted into the box, drawn as soon as it is ready. */
    private StackPane slideSheet(int index, double maxWidth, double maxHeight) {
        PDPage pdfPage = document.getPage(index);
        double ratio = ratio(pdfPage);
        double h = Math.min(maxHeight, maxWidth * ratio);
        StackPane sheet = sheet(h / ratio, h, -1);
        draw(index, done -> {
            if (!hasPicture(sheet)) {
                sheet.getChildren().add(1, view(done, h / ratio, h));
            }
        });
        return sheet;
    }

    /** The comments left on the page: the text of its annotations. */
    private List<String> notes(int index) {
        List<String> notes = new ArrayList<>();
        try {
            for (var annotation : document.getPage(index).getAnnotations()) {
                String text = annotation.getContents();
                if (text != null && !text.isBlank()) {
                    notes.add(text.strip());
                }
            }
        } catch (IOException ignored) {
            // a page whose annotations cannot be read has no notes
        }
        return notes;
    }

    private static ImageView view(Image image, double width, double height) {
        ImageView view = new ImageView(image);
        view.setFitWidth(width);
        view.setFitHeight(height);
        view.setSmooth(true);
        return view;
    }

    private void drawAround(int center) {
        for (int i = Math.max(0, center - 1); i < Math.min(count, center + 3); i++) {
            int index = i;
            if (scrolling() && index < sheets.size()) {
                StackPane sheet = sheets.get(index);
                if (!hasPicture(sheet)) {
                    Image image = images.get(index);
                    if (image != null) {
                        sheet.getChildren().add(1, view(image, sheet.getMinWidth(), sheet.getMinHeight()));
                    } else {
                        draw(index, done -> {
                            if (!hasPicture(sheet)) {
                                sheet.getChildren().add(1, view(done, sheet.getMinWidth(), sheet.getMinHeight()));
                            }
                        });
                    }
                }
            } else if (!images.containsKey(index)) {
                draw(index, done -> {
                });
            }
        }
    }

    private void draw(int index, Consumer<Image> then) {
        Image ready = images.get(index);
        if (ready != null) {
            then.accept(ready);
            return;
        }
        // A page already being drawn keeps every caller, so none is left without its picture.
        waiting.computeIfAbsent(index, i -> new ArrayList<>()).add(then);
        if (!drawing.add(index)) {
            return;
        }
        painter.submit(() -> {
            try {
                var picture = renderer.renderImageWithDPI(index, DPI, ImageType.RGB);
                Image image = toImage(picture);
                Platform.runLater(() -> {
                    drawing.remove(index);
                    images.put(index, image);
                    List<Consumer<Image>> callers = waiting.remove(index);
                    if (callers != null) {
                        callers.forEach(caller -> caller.accept(image));
                    }
                });
            } catch (IOException | RuntimeException e) {
                Platform.runLater(() -> {
                    drawing.remove(index);
                    waiting.remove(index);
                });
            }
        });
    }

    @Override
    public void next() {
        if (scrolling()) {
            scrollToPage(Math.min(count - 1, page + 1));
            return;
        }
        int step = !slides && !presenting && settings.mode() == ReaderSettings.Mode.DOUBLE ? 2 : 1;
        if (page + step < count) {
            page += step;
            show();
            fire();
        }
    }

    @Override
    public void previous() {
        if (scrolling()) {
            scrollToPage(Math.max(0, page - 1));
            return;
        }
        int step = !slides && !presenting && settings.mode() == ReaderSettings.Mode.DOUBLE ? 2 : 1;
        if (page > 0) {
            page = Math.max(0, page - step);
            show();
            fire();
        }
    }

    private void scrollToPage(int index) {
        if (sheets.isEmpty()) {
            return;
        }
        scroll.applyCss();
        scroll.layout();
        double content = column.getHeight();
        double view = scroll.getViewportBounds().getHeight();
        double y = sheets.get(Math.max(0, Math.min(index, sheets.size() - 1))).getBoundsInParent().getMinY() - 24;
        page = index;
        scroll.setVvalue(content > view ? Math.max(0, Math.min(1, y / (content - view))) : 0);
        fire();
    }

    private int pageAtScroll() {
        double content = column.getHeight();
        double view = scroll.getViewportBounds().getHeight();
        double y = scroll.getVvalue() * Math.max(0, content - view) + view / 3;
        int found = 0;
        for (int i = 0; i < sheets.size(); i++) {
            if (sheets.get(i).getBoundsInParent().getMinY() <= y) {
                found = i;
            }
        }
        return found;
    }

    @Override
    public void go(Position position) {
        page = (int) Math.max(0, Math.min(count - 1, Math.round(position.fraction())));
        if (!slides && !presenting && settings.mode() == ReaderSettings.Mode.DOUBLE) {
            page -= page % 2;
        }
        if (scrolling()) {
            int at = page;
            Platform.runLater(() -> scrollToPage(at));
        } else {
            show();
        }
        fire();
    }

    @Override
    public Position position() {
        return new Position(outlineIndex(), page);
    }

    private int outlineIndex() {
        return outlineIndex(page);
    }

    private int outlineIndex(int page) {
        int found = -1;
        for (int i = 0; i < outline.size(); i++) {
            if (outline.get(i).at().chapter() <= page) {
                found = i;
            }
        }
        return Math.max(0, found);
    }

    @Override
    public double progress() {
        return count <= 1 ? 1 : (double) page / (count - 1);
    }

    @Override
    public void seek(double progress) {
        go(new Position(0, Math.round(Math.max(0, Math.min(1, progress)) * (count - 1))));
    }

    @Override
    public String where() {
        boolean two = !slides && !presenting && settings.mode() == ReaderSettings.Mode.DOUBLE && page + 1 < count;
        return (page + 1) + (two ? "–" + (page + 2) : "") + " de " + count;
    }

    @Override
    public String left() {
        int index = outlineIndex();
        if (outline.isEmpty()) {
            return Math.round(progress() * 100) + "%";
        }
        int end = count;
        for (int i = index + 1; i < outline.size(); i++) {
            int start = outline.get(i).at().chapter();
            if (start > page) {
                end = start;
                break;
            }
        }
        int rest = Math.max(0, end - page - 1);
        return rest == 0 ? "Última página do capítulo" : rest + (rest == 1 ? " página" : " páginas") + " até o fim do capítulo";
    }

    @Override
    public String chapterTitle() {
        return outline.isEmpty() ? "" : outline.get(outlineIndex()).title().strip();
    }

    @Override
    public Mark here() {
        return Mark.at(page, 0, 0);
    }

    @Override
    public boolean shows(Mark mark) {
        boolean two = !slides && !presenting && settings.mode() == ReaderSettings.Mode.DOUBLE;
        return mark.chapter() == page || two && mark.chapter() == page + 1;
    }

    /** The marks of a PDF keep the page, from 0, as their chapter. */
    @Override
    public Position positionOf(Mark mark) {
        return new Position(outlineIndex(mark.chapter()), mark.chapter());
    }

    @Override
    public String pageOf(Mark mark) {
        return "p. " + (mark.chapter() + 1);
    }

    @Override
    public String chapterOf(Mark mark) {
        return outline.isEmpty() ? "" : outline.get(outlineIndex(mark.chapter())).title().strip();
    }

    @Override
    public List<Double> chapterMarks() {
        return outline.stream().filter(p -> p.depth() == 0)
                .map(p -> (double) p.at().chapter() / Math.max(1, count - 1)).toList();
    }

    @Override
    public List<Place> contents() {
        return outline;
    }

    @Override
    public void find(String text, Consumer<List<Place>> found) {
        String wanted = plain(text);
        if (wanted.isBlank()) {
            found.accept(List.of());
            return;
        }
        // PDFBox reads one thing at a time: the search waits in line with the pages being drawn.
        painter.submit(() -> {
            List<Place> places = new ArrayList<>();
            {
                try {
                    PDFTextStripper stripper = new PDFTextStripper();
                    for (int i = 0; i < count && places.size() < 100; i++) {
                        stripper.setStartPage(i + 1);
                        stripper.setEndPage(i + 1);
                        String body = stripper.getText(document).replaceAll("\\s+", " ");
                        int at = plain(body).indexOf(wanted);
                        if (at >= 0) {
                            int from = Math.max(0, at - 40);
                            int to = Math.min(body.length(), at + wanted.length() + 60);
                            places.add(new Place((from > 0 ? "…" : "") + body.substring(from, to) + "…", 0, "", Mark.at(i, 0, 0)));
                        }
                    }
                } catch (IOException | RuntimeException ignored) {
                    // what was found so far is shown
                }
            }
            Platform.runLater(() -> found.accept(places));
        });
    }

    @Override
    public int pageCount() {
        return count;
    }

    @Override
    public int page() {
        return page + 1;
    }

    @Override
    public void onMove(Runnable listener) {
        listeners.add(listener);
    }

    private void fire() {
        listeners.forEach(Runnable::run);
    }

    @Override
    public void close() {
        painter.shutdownNow();
        try {
            document.close();
        } catch (IOException ignored) {
            // the file is only read
        }
    }

    private static javafx.scene.image.WritableImage toImage(java.awt.image.BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] pixels = source.getRGB(0, 0, width, height, null, 0, width);
        javafx.scene.image.WritableImage image = new javafx.scene.image.WritableImage(width, height);
        image.getPixelWriter().setPixels(0, 0, width, height, javafx.scene.image.PixelFormat.getIntArgbInstance(),
                pixels, 0, width);
        return image;
    }

    private static String plain(String text) {
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }
}
