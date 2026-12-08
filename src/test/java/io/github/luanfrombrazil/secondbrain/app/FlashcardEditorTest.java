package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.flashcard.Answer;
import io.github.luanfrombrazil.secondbrain.flashcard.Fsrs;
import io.github.luanfrombrazil.secondbrain.flashcard.Mode;
import io.github.luanfrombrazil.secondbrain.property.FlashcardProperty;
import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.vault.Vault;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.ToggleButton;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The section Flashcard of the card editor (2.3.3, Figma 143:13683). The picture only with -Dcapture=true. */
class FlashcardEditorTest {

    @TempDir
    Path root;

    @Test
    void aModeGivesTheCardItsFlashcard() throws Exception {
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Cálculo");
            LevelEditor editor = new LevelEditor(vault, track);
            Card card = editor.createCard("Derivadas parciais", null);
            try {
                Platform.startup(() -> {
                });
            } catch (IllegalStateException alreadyStarted) {
                // started by another test
            }
            Platform.setImplicitExit(false);
            CompletableFuture<Void> done = new CompletableFuture<>();
            List<Card> studied = new ArrayList<>();
            Platform.runLater(() -> {
                try {
                    CardEditorPane[] pane = new CardEditorPane[1];
                    pane[0] = new CardEditorPane(editor, card, new CardEditorPane.Host() {
                        @Override
                        public void edited() {
                            pane[0].refresh();
                        }

                        @Override
                        public void showError(IOException error) {
                            done.completeExceptionally(error);
                        }

                        @Override
                        public void close() {
                        }

                        @Override
                        public void openInnerGraph(Card c) {
                        }

                        @Override
                        public void openNote(Card c) {
                        }

                        @Override
                        public void studyCard(Card c) {
                            studied.add(c);
                        }
                    });
                    Scene scene = new Scene(pane[0], 360, 1400);
                    scene.getStylesheets().add(MainView.class.getResource("secondbrain.css").toExternalForm());
                    pane[0].applyCss();
                    pane[0].layout();
                    assertTrue(card.property(FlashcardProperty.class).isEmpty(), "no flashcard before a mode");
                    chip(pane[0], "Cloze").fire();
                    assertEquals(Mode.CLOZE, card.property(FlashcardProperty.class).orElseThrow().mode());
                    TextArea text = (TextArea) pane[0].lookup(".flashcard-cloze");
                    text.requestFocus();
                    text.setText("Na derivada parcial de f(x, y) em relação a {{c1::x}}, a variável {{c2::y}} é tratada "
                            + "como {{c3::constante}}.");
                    editor.editFlashcard(card, f -> f.setCloze(text.getText()));
                    editor.editFlashcard(card, f -> {
                        Fsrs fsrs = new Fsrs(0.9);
                        Instant now = Instant.now();
                        f.setItem(fsrs.next(fsrs.next(f.item("c1"), Answer.GOOD, now), Answer.GOOD, now));
                        f.setItem(fsrs.next(f.item("c2"), Answer.GOOD, now));
                    });
                    pane[0].refresh();
                    pane[0].applyCss();
                    pane[0].layout();
                    List<String> lines = pane[0].lookupAll(".flashcard-item").stream()
                            .map(row -> ((Label) ((javafx.scene.layout.HBox) row).getChildren().get(2)).getText()).toList();
                    assertEquals(3, lines.size(), "one line per gap: " + lines);
                    assertTrue(lines.get(0).startsWith("Revisão · vence em"), lines.get(0));
                    assertTrue(lines.get(1).startsWith("Aprendendo · em"), lines.get(1));
                    assertEquals("Novo · ainda não estudado", lines.get(2));
                    assertTrue(pane[0].lookupAll(".progress-count").stream()
                            .anyMatch(n -> n instanceof Label l && "3 itens".equals(l.getText())));
                    Button study = (Button) pane[0].lookup(".flashcard-study");
                    study.fire();
                    assertEquals(List.of(card), studied);
                    if ("true".equals(System.getProperty("capture"))) {
                        Node section = pane[0].lookup(".flashcard-modes").getParent();
                        Path folder = Files.createDirectories(Path.of("target", "captures"));
                        javafx.scene.SnapshotParameters fill = new javafx.scene.SnapshotParameters();
                        fill.setFill(javafx.scene.paint.Color.web("#2b2d30"));
                        var image = section.snapshot(fill, null);
                        java.awt.image.BufferedImage output = new java.awt.image.BufferedImage((int) image.getWidth(),
                                (int) image.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
                        for (int y = 0; y < output.getHeight(); y++) {
                            for (int x = 0; x < output.getWidth(); x++) {
                                output.setRGB(x, y, image.getPixelReader().getArgb(x, y));
                            }
                        }
                        javax.imageio.ImageIO.write(output, "png", folder.resolve("editor-flashcard.png").toFile());
                    }
                    chip(pane[0], "Dois sentidos").fire();
                    assertEquals(List.of("front", "back"), card.property(FlashcardProperty.class).orElseThrow().keys());
                    editor.removeFlashcard(card);
                    assertFalse(card.property(FlashcardProperty.class).isPresent());
                    done.complete(null);
                } catch (Throwable e) {
                    done.completeExceptionally(e);
                }
            });
            done.get(30, TimeUnit.SECONDS);
        }
    }

    private static ToggleButton chip(CardEditorPane pane, String name) {
        return pane.lookupAll(".flashcard-mode").stream().map(ToggleButton.class::cast)
                .filter(t -> name.equals(t.getText())).findFirst().orElseThrow();
    }
}
