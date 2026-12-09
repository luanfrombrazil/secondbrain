package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.deck.DeckView;
import io.github.luanfrombrazil.secondbrain.flashcard.Answer;
import io.github.luanfrombrazil.secondbrain.flashcard.Fsrs;
import io.github.luanfrombrazil.secondbrain.flashcard.Mode;
import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.vault.Vault;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The module Baralho (5.11, Figma 142:14079): the cards with a flashcard, a column per phase. */
class DeckViewTest {

    @TempDir
    Path root;

    @Test
    void inTheGraphAPlainCardWithAFlashcardIsDrawnAsOne() throws Exception {
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Cálculo");
            LevelEditor editor = new LevelEditor(vault, track);
            Card card = editor.createCard("Derivadas", null);
            assertEquals(io.github.luanfrombrazil.secondbrain.graph.view.data.Look.TOPIC, TrackGraphBridge.look(track, card));
            editor.editFlashcard(card, f -> {
                f.setMode(Mode.CLOZE);
                f.setCloze("d/dx sen x = {{c1::cos x}}");
            });
            var look = (io.github.luanfrombrazil.secondbrain.graph.view.data.Look.Flashcard) TrackGraphBridge.look(track, card);
            assertEquals("Derivadas", look.deck());
            assertEquals("d/dx sen x = [...]", look.question());
            assertEquals("cos x", look.answer());
            assertEquals(0, look.dueInDays());
            Card typed = editor.createCard("Integrais", null);
            TypeTemplate.apply(track, typed, TypeTemplate.FLASHCARD);
            assertEquals(Mode.BASIC, typed.property(io.github.luanfrombrazil.secondbrain.property.FlashcardProperty.class)
                    .orElseThrow().mode(), "a type can give its cards a flashcard");
            assertEquals("Flashcard", TypeTemplate.label(track, TypeTemplate.FLASHCARD));
            editor.setShape(card, io.github.luanfrombrazil.secondbrain.card.CardShape.TASK);
            assertTrue(TrackGraphBridge.look(track, card)
                    instanceof io.github.luanfrombrazil.secondbrain.graph.view.data.Look.Task, "a shape chosen stays");
        }
    }

    @Test
    void theDeckHasOnlyTheCardsWithAFlashcardInTheColumnOfTheirPhase() throws Exception {
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Cálculo");
            LevelEditor editor = new LevelEditor(vault, track);
            Instant now = Instant.parse("2026-12-07T15:00:00Z");
            Fsrs fsrs = new Fsrs(0.9);
            editor.createCard("Sem flashcard", null);
            Card basic = editor.createCard("Regra da cadeia", null);
            editor.editFlashcard(basic, f -> f.setMode(Mode.BASIC));
            Card cloze = editor.createCard("Derivadas parciais", null);
            editor.editFlashcard(cloze, f -> {
                f.setMode(Mode.CLOZE);
                f.setCloze("Em relação a {{c1::x}}, {{c2::y}} é {{c3::constante}}.");
            });
            Card learning = editor.createCard("Limites laterais", null);
            editor.editFlashcard(learning, f -> {
                f.setMode(Mode.TYPE_ANSWER);
                f.setItem(fsrs.next(f.item("front"), Answer.GOOD, now));
            });
            Card review = editor.createCard("Teorema do valor médio", null);
            editor.editFlashcard(review, f -> {
                f.setMode(Mode.BASIC);
                Instant before = now.minus(Duration.ofDays(5));
                f.setItem(fsrs.next(fsrs.next(f.item("front"), Answer.GOOD, before), Answer.GOOD, before));
            });
            DeckView.Board board = DeckBridge.build(track, editor.level(), now, ZoneId.of("UTC"), 20, 200);
            List<String> names = board.columns().stream().map(DeckView.Column::name).toList();
            assertEquals(List.of("Novo", "Aprendendo", "Revisão", "Reaprendendo"), names);
            assertEquals(List.of("Regra da cadeia", "Derivadas parciais"),
                    board.columns().get(0).items().stream().map(DeckView.Item::title).toList());
            assertEquals("Cloze · 3 itens", board.columns().get(0).items().get(1).mode());
            assertEquals("Nova", board.columns().get(0).items().get(1).due());
            assertEquals(List.of("Limites laterais"),
                    board.columns().get(1).items().stream().map(DeckView.Item::title).toList());
            assertTrue(board.columns().get(1).items().getFirst().due().startsWith("em "));
            assertEquals(1, board.columns().get(2).count());
            assertEquals(4, board.fresh(), "the new questions: one basic, three gaps");
            assertEquals(0, board.learning(), "the learning one is not due yet");

            try {
                Platform.startup(() -> {
                });
            } catch (IllegalStateException alreadyStarted) {
                // started by another test
            }
            Platform.setImplicitExit(false);
            CompletableFuture<Void> done = new CompletableFuture<>();
            List<String> asked = new ArrayList<>();
            Platform.runLater(() -> {
                try {
                    DeckView view = new DeckView();
                    view.setActions(new DeckView.Actions() {
                        @Override
                        public void study() {
                            asked.add("study");
                        }

                        @Override
                        public void studyCard(String cardId) {
                            asked.add("card " + cardId);
                        }

                        @Override
                        public void openCard(String cardId) {
                            asked.add("open " + cardId);
                        }

                        @Override
                        public void selectCard(String cardId) {
                            asked.add("select " + cardId);
                        }
                    });
                    view.show(board);
                    Scene scene = new Scene(view, 1180, 620);
                    scene.getStylesheets().add(MainView.class.getResource("secondbrain.css").toExternalForm());
                    view.applyCss();
                    view.layout();
                    Button study = (Button) view.lookup(".deck-study");
                    assertEquals("Estudar · " + board.total(), study.getText());
                    assertFalse(study.isDisabled());
                    study.fire();
                    assertEquals(List.of("study"), asked);
                    assertEquals(4, view.lookupAll(".deck-card").size(), "one pile per card with a flashcard");
                    if ("true".equals(System.getProperty("capture"))) {
                        Path folder = Files.createDirectories(Path.of("target", "captures"));
                        javafx.scene.SnapshotParameters fill = new javafx.scene.SnapshotParameters();
                        fill.setFill(javafx.scene.paint.Color.web("#1e1f22"));
                        var image = view.snapshot(fill, null);
                        java.awt.image.BufferedImage output = new java.awt.image.BufferedImage((int) image.getWidth(),
                                (int) image.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
                        for (int y = 0; y < output.getHeight(); y++) {
                            for (int x = 0; x < output.getWidth(); x++) {
                                output.setRGB(x, y, image.getPixelReader().getArgb(x, y));
                            }
                        }
                        javax.imageio.ImageIO.write(output, "png", folder.resolve("baralho.png").toFile());
                    }
                    done.complete(null);
                } catch (Throwable e) {
                    done.completeExceptionally(e);
                }
            });
            done.get(30, TimeUnit.SECONDS);
        }
    }
}
