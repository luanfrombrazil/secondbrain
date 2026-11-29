package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.ui.WindowFrame;
import io.github.luanfrombrazil.secondbrain.vault.Vault;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The window buttons in a real window, normal and maximized, saved to target/captures.
 * Only runs with: mvn test -Dcapture=true -Dtest=WindowButtonsCaptureTest
 */
@EnabledIfSystemProperty(named = "capture", matches = "true")
class WindowButtonsCaptureTest {

    @TempDir
    Path root;

    @Test
    void maximizeTurnsIntoRestoreAndBack() throws Exception {
        Path folder = Path.of("target", "captures");
        Files.createDirectories(folder);
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Engenharia de Computação");
            new LevelEditor(vault, track).createCard("Cálculo I", null);
            CompletableFuture<Void> done = new CompletableFuture<>();
            Platform.startup(() -> {
                try {
                    Stage stage = new Stage(StageStyle.UNDECORATED);
                    MainView view = new MainView(vault);
                    view.getStyleClass().add("app-frame");
                    Scene scene = new Scene(view, 1280, 760);
                    scene.getStylesheets().add(MainView.class.getResource("secondbrain.css").toExternalForm());
                    stage.setScene(scene);
                    stage.setX(80);
                    stage.setY(80);
                    stage.show();
                    Button maximize = (Button) view.lookupAll(".window-button").stream().skip(1).findFirst().orElseThrow();
                    assertEquals("Maximizar", maximize.getTooltip().getText());
                    capture(scene, folder, "window-normal");

                    WindowFrame.toggleMaximize(stage);
                    view.applyCss();
                    view.layout();
                    assertTrue(WindowFrame.isMaximized(stage));
                    assertEquals("Restaurar", maximize.getTooltip().getText());
                    capture(scene, folder, "window-maximized");

                    WindowFrame.toggleMaximize(stage);
                    assertFalse(WindowFrame.isMaximized(stage));
                    assertEquals("Maximizar", maximize.getTooltip().getText());
                    stage.close();
                    view.close();
                    done.complete(null);
                } catch (Throwable t) {
                    done.completeExceptionally(t);
                }
            });
            done.get(60, TimeUnit.SECONDS);
        }
    }

    /** The whole window, its top right corner and its top left (the tabs), each zoomed twice. */
    private static void capture(Scene scene, Path folder, String name) throws java.io.IOException {
        scene.getRoot().applyCss();
        scene.getRoot().layout();
        WritableImage image = scene.snapshot(null);
        BufferedImage full = new BufferedImage((int) image.getWidth(), (int) image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < full.getHeight(); y++) {
            for (int x = 0; x < full.getWidth(); x++) {
                full.setRGB(x, y, image.getPixelReader().getArgb(x, y));
            }
        }
        ImageIO.write(full, "png", folder.resolve(name + ".png").toFile());
        int width = full.getWidth();
        write(full.getSubimage(width - 360, 0, 360, 64), folder.resolve(name + "-top-right.png"));
        write(full.getSubimage(0, 0, Math.min(640, width), 64), folder.resolve(name + "-top-left.png"));
    }

    private static void write(BufferedImage part, Path file) throws java.io.IOException {
        BufferedImage zoomed = new BufferedImage(part.getWidth() * 2, part.getHeight() * 2, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = zoomed.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(part, 0, 0, zoomed.getWidth(), zoomed.getHeight(), null);
        g.dispose();
        ImageIO.write(zoomed, "png", file.toFile());
    }
}
