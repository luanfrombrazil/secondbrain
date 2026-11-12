package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.graph.view.GraphRenderer.Control;
import io.github.luanfrombrazil.secondbrain.graph.view.GraphRenderer.Control.Kind;
import io.github.luanfrombrazil.secondbrain.graph.view.GraphView;
import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.vault.Vault;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Only runs with: mvn test -Dcapture=true -Dtest=MainViewScreenshotTest */
@EnabledIfSystemProperty(named = "capture", matches = "true")
class MainViewScreenshotTest {

    @TempDir
    Path root;

    @Test
    void mainScreenShowsAVaultAndAcceptsAConnection() throws Exception {
        Path folder = Path.of("target", "captures");
        Files.createDirectories(folder);
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Engenharia de Computação");
            LevelEditor setup = new LevelEditor(vault, track);
            Card first = setup.createCard("Cálculo I", null);
            Card second = setup.createCard("Cálculo II", null);
            Card third = setup.createCard("Estatística", null);
            setup.connect(first.id(), second.id());
            setup.createCard("Card solto", new double[]{500, 400});
            setup.addTask(first, "Lista 1");
            setup.addTask(first, "Lista 2");
            setup.addTask(first, "Revisão para a prova");
            setup.setTaskDone(first, 0, true);
            setup.addText(first, "Professor", "Ana Souza");
            setup.setProgressShown(first, true);
            Files.writeString(vault.notePath(first), io.github.luanfrombrazil.secondbrain.note.NoteDocument.compose(
                    track.preamble(), first.title(), "\\begin{document}\n\\section{Limites}\n\\section{Derivadas}\n\\end{document}"));

            CompletableFuture<Void> done = new CompletableFuture<>();
            Platform.startup(() -> {
                try {
                    MainView view = new MainView(vault);
                    Scene scene = new Scene(view, 1500, 900);
                    scene.getStylesheets().add(MainView.class.getResource("secondbrain.css").toExternalForm());
                    view.connect(second.id(), third.id());
                    view.connect(first.id(), third.id());
                    view.applyCss();
                    view.layout();
                    view.graphView().camera().zoomAtCursor(700, 300, 1.6);
                    view.graphView().focusCard(first.id());
                    view.graphView().settle();
                    view.graphView().drawNow();
                    write(scene.snapshot(null), folder.resolve("main-view.png"));

                    // Up close: the arrow expands the card, and a checkbox only visible expanded ticks a task.
                    var graph = view.graphView();
                    while (graph.camera().scale() < 1.3) {
                        graph.camera().zoomAtCursor(700, 450, 1.25);
                        graph.settle();
                    }
                    graph.focusCard(first.id());
                    graph.settle();
                    graph.drawNow();
                    click(graph, control(graph, first.id(), Kind.EXPAND, -1));
                    graph.drawNow();
                    if (!graph.isExpanded(first.id())) {
                        throw new AssertionError("The arrow did not expand the card");
                    }
                    write(scene.snapshot(null), folder.resolve("expanded-card.png"));
                    click(graph, control(graph, first.id(), Kind.TASK, 2));
                    graph.drawNow();
                    if (!graph.card(first.id()).tasks().get(2).done()) {
                        throw new AssertionError("The checkbox did not tick the task");
                    }
                    write(scene.snapshot(null), folder.resolve("expanded-card-ticked.png"));
                    click(graph, control(graph, first.id(), Kind.EXPAND, -1));
                    if (graph.isExpanded(first.id())) {
                        throw new AssertionError("The arrow did not collapse the card");
                    }

                    // The board: the same cards, one column per state; a move changes the state.
                    view.showKanban(true);
                    view.applyCss();
                    view.layout();
                    write(scene.snapshot(null), folder.resolve("kanban.png"));
                    view.moveCard(third.id(), "done");
                    view.applyCss();
                    view.layout();
                    var doneColumn = view.kanbanView().columns().stream()
                            .filter(c -> "done".equals(c.id())).findFirst().orElseThrow();
                    if (doneColumn.cards().stream().noneMatch(c -> c.id().equals(third.id()))) {
                        throw new AssertionError("Moving the card did not put it in the Concluído column");
                    }
                    // Without a window there is no pulse, and the scroll pane would show its old cached picture.
                    write(view.kanbanView().getContent().snapshot(null, null), folder.resolve("kanban-moved.png"));
                    view.showKanban(false);
                    @SuppressWarnings({"rawtypes", "unchecked"}) javafx.scene.control.TreeView tree = (javafx.scene.control.TreeView) view.explorer();
                    tree.getSelectionModel().select(((javafx.scene.control.TreeItem) tree.getRoot().getChildren().getFirst()).getChildren().getFirst());
                    javafx.event.Event.fireEvent(tree, new javafx.scene.input.MouseEvent(
                            javafx.scene.input.MouseEvent.MOUSE_CLICKED, 50, 50, 50, 50,
                            javafx.scene.input.MouseButton.PRIMARY, 2, false, false, false, false,
                            true, false, false, false, false, false, null));
                    if (!view.editingNoteWithCard()) {
                        throw new AssertionError("Double click in the explorer did not open the card and its note");
                    }
                    done.complete(null);
                } catch (Throwable e) {
                    done.completeExceptionally(e);
                }
            });
            done.get(60, TimeUnit.SECONDS);
            assertEquals(2, third.dependencies().size());
        }
    }

    private static Control control(GraphView graph, String cardId, Kind kind, int index) {
        return graph.controls().stream()
                .filter(c -> c.cardId().equals(cardId) && c.kind() == kind && c.index() == index)
                .findFirst().orElseThrow(() -> new AssertionError("No " + kind + " " + index + " drawn on the card"));
    }

    private static void click(GraphView graph, Control control) {
        // The event takes scene coordinates; the controls are in the canvas's own.
        var point = graph.canvas().localToScene(control.x() + control.width() / 2, control.y() + control.height() / 2);
        double x = point.getX();
        double y = point.getY();
        javafx.event.Event.fireEvent(graph.canvas(), new javafx.scene.input.MouseEvent(
                javafx.scene.input.MouseEvent.MOUSE_CLICKED, x, y, x, y,
                javafx.scene.input.MouseButton.PRIMARY, 1, false, false, false, false,
                true, false, false, false, false, true, null));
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
