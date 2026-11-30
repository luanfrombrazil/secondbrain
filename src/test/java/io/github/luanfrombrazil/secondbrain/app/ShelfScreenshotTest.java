package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.library.LibraryItem;
import io.github.luanfrombrazil.secondbrain.library.LibraryScanner;
import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.vault.Vault;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Only runs with: mvn test -Dcapture=true -Dtest=ShelfScreenshotTest */
@EnabledIfSystemProperty(named = "capture", matches = "true")
class ShelfScreenshotTest {

    @TempDir
    Path root;

    @Test
    void shelfShowsTheBiblioteca() throws Exception {
        Path folder = Path.of("target", "captures");
        Files.createDirectories(folder);
        Path vaultFolder = Files.createDirectories(root.resolve("acervo"));
        Path library = Files.createDirectories(root.resolve("Biblioteca"));
        Path calculus = pdf(library.resolve("Calculo/stewart-calculo-vol1.pdf"), "Cálculo, vol. 1", "James Stewart", 540, null);
        pdf(library.resolve("Calculo/strang-algebra.pdf"), "Álgebra Linear e suas Aplicações", "Gilbert Strang", 444, null);
        pdf(library.resolve("Computacao/tanenbaum-so.pdf"), "Sistemas Operacionais Modernos", "Andrew Tanenbaum", 864, null);
        epub(library.resolve("Leituras/geb.epub"), "Gödel, Escher, Bach", "Douglas Hofstadter", "Basic Books", "1979");
        epub(library.resolve("Leituras/cien-anos.epub"), "Cien años de soledad", "G. García Márquez", "Sudamericana", "1967");
        pdf(library.resolve("Slides/regra-da-cadeia.pdf"), "Regra da cadeia", "Aula 7 · Cálculo II", 18, null);
        pdf(library.resolve("Artigos/attention.pdf"), "Attention Is All You Need", "Vaswani et al.", 15,
                "The dominant sequence transduction models are based on complex recurrent networks. doi:10.48550/arXiv.1706.03762");

        var scan = LibraryScanner.scan(library, Map.of());
        if (scan.items().size() != 7) {
            throw new AssertionError("Expected 7 documents, found " + scan.items().size());
        }
        LibraryItem geb = scan.items().stream().filter(i -> i.title().startsWith("Gödel")).findFirst().orElseThrow();
        if (!"Basic Books".equals(geb.publisher()) || geb.format() != LibraryItem.Format.EPUB) {
            throw new AssertionError("The EPUB data was not read: " + geb);
        }
        LibraryItem article = scan.items().stream().filter(i -> i.kind() == LibraryItem.Kind.ARTICLE).findFirst().orElseThrow();
        if (!"10.48550/arXiv.1706.03762".equals(article.doi())) {
            throw new AssertionError("The DOI was not found: " + article.doi());
        }

        try (Vault vault = Vault.open(vaultFolder)) {
            Track track = vault.createTrack("Engenharia de Computação");
            LevelEditor setup = new LevelEditor(vault, track);
            Card card = setup.createCard("Cálculo II", null);
            var element = vault.addFile(card, calculus, false);
            card.links().add(element.id());
            vault.saveCard(track, card, null);
            vault.saveSettings(Map.of("libraryFolder", library.toString()));
            vault.saveData("reading", Map.of(
                    "Calculo/stewart-calculo-vol1.pdf", Map.of("page", 182, "opened", 2L,
                            "marks", List.of(Map.of("at", 0.1, "color", "yellow"), Map.of("at", 0.5, "color", "pink"))),
                    "Leituras/geb.epub", Map.of("progress", 0.62, "opened", 1L)));

            CompletableFuture<Void> done = new CompletableFuture<>();
            Platform.startup(() -> {
                try {
                    MainView view = new MainView(vault);
                    Scene scene = new Scene(view, 1440, 900);
                    scene.getStylesheets().add(MainView.class.getResource("secondbrain.css").toExternalForm());
                    view.showView("shelf");
                    waitFor(() -> view.shelfView().shownIds().size() == 7, () -> {
                        view.applyCss();
                        view.layout();
                        write(scene.snapshot(null), folder.resolve("shelf-all.png"));
                        view.shelfView().setKind(io.github.luanfrombrazil.secondbrain.shelf.ShelfView.Kind.BOOK);
                        view.applyCss();
                        view.layout();
                        write(scene.snapshot(null), folder.resolve("shelf-books.png"));
                        view.shelfView().setKind(null);
                        view.shelfView().setCarousel(true);
                        view.applyCss();
                        view.layout();
                        // Without a window there is no pulse: the scroll pane would show its old picture.
                        write(view.lookup(".shelf-content").snapshot(null, null), folder.resolve("shelf-tracks.png"));
                        view.showView("graph");
                        view.setViewHidden("graph", true);
                        if (!view.centerShows().equals("home")) {
                            throw new AssertionError("Hiding the open module did not bring the start page");
                        }
                        view.applyCss();
                        view.layout();
                        write(scene.snapshot(null), folder.resolve("home-reading.png"));
                        done.complete(null);
                    }, done);
                } catch (Throwable e) {
                    done.completeExceptionally(e);
                }
            });
            done.get(60, TimeUnit.SECONDS);
        }
    }

    private interface Step {
        void run() throws Exception;
    }

    /** The Biblioteca is read in the background: waits for it on the FX thread, then goes on. */
    private static void waitFor(java.util.function.BooleanSupplier ready, Step then, CompletableFuture<Void> done) {
        javafx.animation.AnimationTimer timer = new javafx.animation.AnimationTimer() {
            private final long start = System.nanoTime();

            @Override
            public void handle(long now) {
                if (ready.getAsBoolean() || now - start > 20_000_000_000L) {
                    stop();
                    try {
                        if (!ready.getAsBoolean()) {
                            throw new AssertionError("The Biblioteca was not read in time");
                        }
                        then.run();
                    } catch (Throwable e) {
                        done.completeExceptionally(e);
                    }
                }
            }
        };
        timer.start();
    }

    static Path pdf(Path file, String title, String author, int pages, String subject) throws Exception {
        Files.createDirectories(file.getParent());
        try (PDDocument document = new PDDocument()) {
            for (int i = 0; i < pages; i++) {
                document.addPage(new PDPage());
            }
            PDDocumentInformation info = document.getDocumentInformation();
            info.setTitle(title);
            info.setAuthor(author);
            if (subject != null) {
                info.setSubject(subject);
            }
            document.save(file.toFile());
        }
        return file;
    }

    static Path epub(Path file, String title, String author, String publisher, String year) throws Exception {
        Files.createDirectories(file.getParent());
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
                      <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                        <dc:title>%s</dc:title><dc:creator>%s</dc:creator>
                        <dc:publisher>%s</dc:publisher><dc:date>%s-01-01</dc:date>
                      </metadata>
                      <manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/></manifest>
                      <spine><itemref idref="c1"/></spine>
                    </package>""".formatted(title, author, publisher, year));
            put(zip, "OEBPS/c1.xhtml", """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <html xmlns="http://www.w3.org/1999/xhtml"><head><title>1</title></head>
                    <body><h1>Capítulo 1</h1><p>Texto do primeiro capítulo.</p></body></html>""");
        }
        return file;
    }

    private static void put(ZipOutputStream zip, String name, String text) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static void write(WritableImage image, Path file) throws java.io.IOException {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        BufferedImage output = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        PixelReader reader = image.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                output.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        ImageIO.write(output, "png", file.toFile());
    }
}
