package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.CardShape;
import io.github.luanfrombrazil.secondbrain.card.CardType;
import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.ui.IconPicker;
import io.github.luanfrombrazil.secondbrain.ui.NewMenu;
import io.github.luanfrombrazil.secondbrain.vault.Vault;
import javafx.application.Platform;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.image.WritableImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Only runs with: mvn test -Dcapture=true -Dtest=NewMenuScreenshotTest */
@EnabledIfSystemProperty(named = "capture", matches = "true")
class NewMenuScreenshotTest {

    @TempDir
    Path root;

    @Test
    void theNewMenuShowsIconsAndFilters() throws Exception {
        Path folder = Files.createDirectories(Path.of("target", "captures"));
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Engenharia de Computação");
            LevelEditor setup = new LevelEditor(vault, track);
            CardType lab = setup.createType("Laboratório");
            setup.setTypeIcon(lab.id(), "flask");
            CardType course = setup.createType("Disciplina");
            setup.setTypeShape(course.id(), CardShape.CONTAINER);
            setup.createType("Aula");
            CardType exam = setup.createType("asdasd");
            setup.setTypeShape(exam.id(), CardShape.TASK);
            CompletableFuture<String> chosen = new CompletableFuture<>();
            CompletableFuture<Void> done = new CompletableFuture<>();
            try {
                Platform.startup(() -> {
                });
            } catch (IllegalStateException alreadyStarted) {
                // started by another test
            }
            Platform.runLater(() -> {
                try {
                    List<NewMenu.Item> types = MainView.newMenuTypes(track);
                    // The icon chosen in the settings is the one in the menu; without one, the shape's.
                    NewMenu.Item labItem = types.stream().filter(i -> i.name().equals("Laboratório")).findFirst().orElseThrow();
                    NewMenu.Item courseItem = types.stream().filter(i -> i.name().equals("Disciplina")).findFirst().orElseThrow();
                    if (!"flask".equals(labItem.icon()) || !"group".equals(courseItem.icon())) {
                        throw new AssertionError("Icons: " + types);
                    }
                    NewMenu menu = new NewMenu(MainView.NEW_HEADS, types, chosen::complete);
                    if (!menu.shownNames().equals(List.of("Card", "Atividade", "Módulo", "Nota", "Vídeo", "Projeto", "asdasd", "Aula", "Disciplina", "Laboratório"))) {
                        throw new AssertionError("Order: " + menu.shownNames());
                    }
                    Scene scene = new Scene(new Group(menu.node()));
                    scene.getStylesheets().add(MainView.class.getResource("secondbrain.css").toExternalForm());
                    menu.node().applyCss();
                    ((javafx.scene.Parent) menu.node()).layout();
                    write(scene.snapshot(null), folder.resolve("new-menu.png"));
                    menu.type("labora");
                    if (!menu.shownNames().equals(List.of("Laboratório"))) {
                        throw new AssertionError("Filter: " + menu.shownNames());
                    }
                    ((javafx.scene.Parent) menu.node()).layout();
                    write(scene.snapshot(null), folder.resolve("new-menu-search.png"));
                    menu.type("");
                    for (int i = 0; i < 6; i++) {
                        menu.move(1);
                    }
                    if (!"Aula".equals(menu.markedName())) {
                        throw new AssertionError("Arrows: " + menu.markedName());
                    }
                    menu.take();
                    IconPicker picker = new IconPicker("flask", icon -> {
                    });
                    picker.type("prova");
                    if (picker.shownCount() != 1) {
                        throw new AssertionError("Icon search: " + picker.shownCount());
                    }
                    picker.type("");
                    Scene pickerScene = new Scene(new Group(picker.node()));
                    pickerScene.getStylesheets().add(MainView.class.getResource("secondbrain.css").toExternalForm());
                    picker.node().applyCss();
                    ((javafx.scene.Parent) picker.node()).layout();
                    write(pickerScene.snapshot(null), folder.resolve("icon-picker.png"));
                    done.complete(null);
                } catch (Throwable e) {
                    done.completeExceptionally(e);
                }
            });
            done.get(30, TimeUnit.SECONDS);
            String aula = track.types().stream().filter(t -> t.name().equals("Aula")).findFirst().orElseThrow().id();
            if (!aula.equals(chosen.get(1, TimeUnit.SECONDS))) {
                throw new AssertionError("Enter took another row");
            }
        }
    }

    private static void write(WritableImage image, Path file) throws java.io.IOException {
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        java.awt.image.BufferedImage output = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                output.setRGB(x, y, image.getPixelReader().getArgb(x, y));
            }
        }
        ImageIO.write(output, "png", file.toFile());
    }
}
