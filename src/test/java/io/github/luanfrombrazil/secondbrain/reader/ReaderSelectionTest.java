package io.github.luanfrombrazil.secondbrain.reader;

import javafx.animation.AnimationTimer;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.MenuItem;
import javafx.scene.input.MouseButton;
import javafx.scene.robot.Robot;
import javafx.scene.text.TextFlow;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * With the real mouse: dragging over the text of an EPUB selects it in each mode, the menu does
 * not open by itself, and a right click on the selection opens it. The same on a PDF page.
 * Only runs with: mvn test -Dcapture=true -Dtest=ReaderSelectionTest
 */
@EnabledIfSystemProperty(named = "capture", matches = "true")
class ReaderSelectionTest {

    @TempDir
    Path folder;

    @Test
    void dragSelectsAndTheMenuWaitsForTheRightClick() throws Exception {
        Path book = epub(folder.resolve("livro.epub"));
        Path pdf = pdf(folder.resolve("aula.pdf"));
        CompletableFuture<Void> done = new CompletableFuture<>();
        try {
            Platform.startup(() -> {
            });
        } catch (IllegalStateException alreadyStarted) {
            // started by another test
        }
        // The window of one test closing must not end the toolkit for the next.
        Platform.setImplicitExit(false);
        Platform.runLater(() -> {
            try {
                ReaderView reader = ReaderView.open(book, "Livro", ReaderSettings.DEFAULT, 0, 0, host());
                Scene scene = new Scene(reader, 1300, 800);
                scene.getStylesheets().add(getClass().getResource(
                        "/io/github/luanfrombrazil/secondbrain/app/secondbrain.css").toExternalForm());
                io.github.luanfrombrazil.secondbrain.ui.PopupGuard.install(scene);
                Stage stage = new Stage();
                stage.setScene(scene);
                stage.setX(40);
                stage.setY(40);
                stage.show();
                Steps steps = new Steps(done);
                for (ReaderSettings.Mode mode : List.of(ReaderSettings.Mode.SINGLE, ReaderSettings.Mode.DOUBLE,
                        ReaderSettings.Mode.SCROLL)) {
                    steps.then(() -> reader.use(ReaderSettings.DEFAULT.with(mode)));
                    steps.pause(20);
                    selectAndRightClick(steps, () -> firstLine(reader, false), mode.toString());
                    selectAndRightClick(steps, () -> firstLine(reader, true), mode + ", in a table");
                }
                steps.then(() -> {
                    try {
                        ReaderView pdfReader = ReaderView.open(pdf, "Aula", ReaderSettings.DEFAULT, 0, 0, host());
                        scene.setRoot(pdfReader);
                        steps.holder[0] = pdfReader;
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
                steps.pause(60);
                selectAndRightClick(steps, () -> pdfLine(steps.holder[0]), "PDF");
                steps.then(() -> {
                    stage.close();
                    done.complete(null);
                });
                steps.start();
            } catch (Throwable e) {
                done.completeExceptionally(e);
            }
        });
        done.get(90, TimeUnit.SECONDS);
    }

    @Test
    void theButtonOfAnOpenDrawerClosesIt() throws Exception {
        Path book = epub(folder.resolve("gavetas.epub"));
        CompletableFuture<Void> done = new CompletableFuture<>();
        try {
            Platform.startup(() -> {
            });
        } catch (IllegalStateException alreadyStarted) {
            // started by another test
        }
        // The window of one test closing must not end the toolkit for the next.
        Platform.setImplicitExit(false);
        Platform.runLater(() -> {
            try {
                ReaderView reader = ReaderView.open(book, "Livro", ReaderSettings.DEFAULT, 0, 0, host());
                Scene scene = new Scene(reader, 1300, 800);
                scene.getStylesheets().add(getClass().getResource(
                        "/io/github/luanfrombrazil/secondbrain/app/secondbrain.css").toExternalForm());
                io.github.luanfrombrazil.secondbrain.ui.PopupGuard.install(scene);
                Stage stage = new Stage();
                stage.setScene(scene);
                stage.setX(40);
                stage.setY(40);
                stage.show();
                stage.toFront();
                reader.setControlsShown(true);
                Robot robot = new Robot();
                Steps steps = new Steps(done);
                steps.pause(40);
                List<String> buttons = List.of("Sumário", "Buscar no livro", "Aa");
                for (String name : buttons) {
                    click(steps, robot, reader, name);
                    steps.then(() -> expectOpen(reader, buttons, name));
                    click(steps, robot, reader, name);
                    steps.then(() -> expectOpen(reader, buttons, null));
                }
                // Each button changes from the drawer of the one before to its own; Esc closes the last.
                for (String name : List.of("Sumário", "Aa", "Buscar no livro")) {
                    click(steps, robot, reader, name);
                    steps.then(() -> expectOpen(reader, buttons, name));
                }
                steps.then(() -> robot.keyType(javafx.scene.input.KeyCode.ESCAPE));
                steps.pause(10);
                steps.then(() -> expectOpen(reader, buttons, null));
                steps.then(() -> {
                    stage.close();
                    done.complete(null);
                });
                steps.start();
            } catch (Throwable e) {
                done.completeExceptionally(e);
            }
        });
        done.get(60, TimeUnit.SECONDS);
    }

    private static Node button(ReaderView reader, String name) {
        return reader.lookupAll("*").stream().filter(n -> name.equals(n.getAccessibleText())
                || n instanceof javafx.scene.control.ToggleButton toggle && name.equals(toggle.getText())).findFirst().orElseThrow();
    }

    private static void click(Steps steps, Robot robot, ReaderView reader, String name) {
        steps.then(() -> {
            Node button = button(reader, name);
            Bounds box = button.localToScreen(button.getLayoutBounds());
            robot.mouseMove(box.getCenterX(), box.getCenterY());
        });
        steps.pause(5);
        steps.then(() -> robot.mousePress(MouseButton.PRIMARY));
        steps.pause(5);
        steps.then(() -> robot.mouseRelease(MouseButton.PRIMARY));
        steps.pause(12);
    }

    /** Only the drawer of that button is open, and only that button is marked. */
    private static void expectOpen(ReaderView reader, List<String> buttons, String open) {
        for (String name : buttons) {
            boolean marked = button(reader, name).getPseudoClassStates().stream()
                    .anyMatch(s -> s.getPseudoClassName().equals("on") || s.getPseudoClassName().equals("selected"));
            if (marked != name.equals(open)) {
                throw new AssertionError("open: " + open + ", but " + name + (marked ? " is" : " is not") + " marked");
            }
        }
        boolean drawer = reader.lookup(".reader-drawer").isVisible();
        boolean aa = reader.lookup(".reader-aa").isVisible();
        if (aa != "Aa".equals(open) || drawer != (open != null && !aa)) {
            throw new AssertionError("open: " + open + ", drawer " + drawer + ", Aa " + aa);
        }
    }

    /** Presses at the start of the line, drags along it, lets go, then right-clicks on the selection. */
    private static void selectAndRightClick(Steps steps, java.util.function.Supplier<Bounds> line, String where) {
        Robot robot = new Robot();
        double[] at = new double[4];
        steps.then(() -> {
            Bounds b = line.get();
            if (b == null) {
                throw new AssertionError(where + ": no text on screen");
            }
            at[0] = b.getMinX() + 4;
            at[1] = b.getMinY() + Math.min(10, b.getHeight() / 2);
            at[2] = b.getMinX() + Math.min(260, b.getWidth() - 4);
            at[3] = at[1];
            robot.mouseMove(at[0], at[1]);
        });
        steps.pause(3);
        steps.then(() -> robot.mousePress(MouseButton.PRIMARY));
        steps.pause(3);
        for (int i = 1; i <= 6; i++) {
            int step = i;
            steps.then(() -> robot.mouseMove(at[0] + (at[2] - at[0]) * step / 6, at[1]));
            steps.pause(2);
        }
        steps.then(() -> robot.mouseRelease(MouseButton.PRIMARY));
        steps.pause(6);
        steps.then(() -> {
            if (menu() != null) {
                throw new AssertionError(where + ": the menu opened by itself after the selection");
            }
            robot.mouseMove((at[0] + at[2]) / 2, at[1]);
        });
        steps.pause(3);
        steps.then(() -> robot.mouseClick(MouseButton.SECONDARY));
        steps.pause(8);
        steps.then(() -> {
            ContextMenu menu = menu();
            if (menu == null) {
                throw new AssertionError(where + ": a right click on the selection opened no menu");
            }
            menu.hide();
        });
        steps.pause(3);
    }

    private static ContextMenu menu() {
        for (Window window : Window.getWindows()) {
            if (window instanceof ContextMenu menu && menu.isShowing()) {
                for (MenuItem item : menu.getItems()) {
                    if ("Copiar".equals(item.getText())) {
                        return menu;
                    }
                }
            }
        }
        return null;
    }

    /** The screen box of the first paragraph shown whole, or of the first cell of a table. */
    private static Bounds firstLine(ReaderView reader, boolean inTable) {
        for (Node node : reader.lookupAll("TextFlow")) {
            if (node instanceof TextFlow flow && flow.getProperties().containsKey(SelectionLayer.BLOCK)
                    && visible(flow) && inTable == inTable(flow)) {
                Bounds box = flow.localToScreen(flow.getLayoutBounds());
                Bounds view = reader.localToScreen(reader.getLayoutBounds());
                if (box != null && box.getMinY() > view.getMinY() + 60 && box.getMaxY() < view.getMaxY() - 60) {
                    return box;
                }
            }
        }
        return null;
    }

    private static boolean inTable(Node node) {
        for (Node at = node; at != null; at = at.getParent()) {
            if (at.getStyleClass().contains("reader-table-row")) {
                return true;
            }
        }
        return false;
    }

    private static Bounds pdfLine(ReaderView reader) {
        for (Node node : reader.lookupAll(".pdf-text-layer")) {
            if (visible(node)) {
                Bounds box = node.localToScreen(node.getLayoutBounds());
                // The text of the generated page starts near the top left.
                return new javafx.geometry.BoundingBox(box.getMinX() + box.getWidth() * 0.12,
                        box.getMinY() + box.getHeight() * 0.105, box.getWidth() * 0.6, 20);
            }
        }
        return null;
    }

    private static boolean visible(Node node) {
        for (Node at = node; at != null; at = at.getParent()) {
            if (!at.isVisible()) {
                return false;
            }
        }
        return node.getScene() != null;
    }

    private static ReaderView.Host host() {
        return new ReaderView.Host() {
            @Override
            public void back() {
            }

            @Override
            public void moved(int chapter, double fraction, int page, int pages, double progress) {
            }

            @Override
            public void settingsChanged(ReaderSettings settings) {
            }

            @Override
            public void theater(boolean on) {
            }
        };
    }

    /** Steps run one per pulse, with waits in pulses between them. */
    private static final class Steps {
        private final Deque<Runnable> queue = new ArrayDeque<>();
        private final CompletableFuture<Void> done;
        final ReaderView[] holder = new ReaderView[1];

        Steps(CompletableFuture<Void> done) {
            this.done = done;
        }

        void then(Runnable step) {
            queue.add(step);
        }

        void pause(int pulses) {
            for (int i = 0; i < pulses; i++) {
                queue.add(() -> {
                });
            }
        }

        void start() {
            new AnimationTimer() {
                @Override
                public void handle(long now) {
                    Runnable next = queue.poll();
                    if (next == null) {
                        stop();
                        return;
                    }
                    try {
                        next.run();
                    } catch (Throwable e) {
                        stop();
                        done.completeExceptionally(e);
                    }
                }
            }.start();
        }
    }

    static Path epub(Path file) throws Exception {
        try (OutputStream out = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(out)) {
            put(zip, "mimetype", "application/epub+zip");
            put(zip, "META-INF/container.xml", """
                    <?xml version="1.0"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                    </container>""");
            put(zip, "OEBPS/content.opf", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Livro</dc:title></metadata>
                      <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                      <spine><itemref idref="c1"/></spine>
                    </package>""");
            StringBuilder body = new StringBuilder("<h1>Introdução</h1><table><tr><th>Função</th><th>Derivada</th></tr>"
                    + "<tr><td>seno de x</td><td>cosseno de x</td></tr></table>");
            for (int i = 1; i <= 30; i++) {
                body.append("<p>Parágrafo ").append(i).append(". Suponha que você precise derivar a função composta; ")
                        .append("a regra da cadeia resolve: deriva-se a função de fora, avaliada na de dentro, ")
                        .append("e multiplica-se pela derivada da função de dentro.</p>");
            }
            put(zip, "OEBPS/c1.xhtml", "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>1</title></head><body>"
                    + body + "</body></html>");
        }
        return file;
    }

    static Path pdf(Path file) throws Exception {
        try (org.apache.pdfbox.pdmodel.PDDocument document = new org.apache.pdfbox.pdmodel.PDDocument()) {
            org.apache.pdfbox.pdmodel.PDPage page = new org.apache.pdfbox.pdmodel.PDPage();
            document.addPage(page);
            try (var content = new org.apache.pdfbox.pdmodel.PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(
                        org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 14);
                content.newLineAtOffset(72, 690);
                content.showText("A regra da cadeia deriva a funcao composta por partes.");
                content.endText();
            }
            document.save(file.toFile());
        }
        return file;
    }

    private static void put(ZipOutputStream zip, String name, String text) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }
}
