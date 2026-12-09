package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.deck.StudyView;
import io.github.luanfrombrazil.secondbrain.flashcard.Answer;
import io.github.luanfrombrazil.secondbrain.flashcard.FlashcardSettings;
import io.github.luanfrombrazil.secondbrain.flashcard.Fsrs;
import io.github.luanfrombrazil.secondbrain.flashcard.Mode;
import io.github.luanfrombrazil.secondbrain.flashcard.Phase;
import io.github.luanfrombrazil.secondbrain.flashcard.Study;
import io.github.luanfrombrazil.secondbrain.flashcard.StudySession;
import io.github.luanfrombrazil.secondbrain.property.FlashcardProperty;
import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.vault.Vault;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.text.Text;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The study session (5.11, Figma 142:14222). The pictures only with -Dcapture=true. */
class StudySessionTest {

    private static final ZoneId UTC = ZoneId.of("UTC");

    @TempDir
    Path root;

    @Test
    void theSessionAsksEachQuestionAndBringsBackTheLearningOnes() {
        FlashcardProperty cloze = new FlashcardProperty();
        cloze.setMode(Mode.CLOZE);
        cloze.setCloze("{{c1::a}} {{c2::b}}");
        Instant now = Instant.parse("2026-12-09T12:00:00Z");
        LocalDate today = now.atZone(UTC).toLocalDate();
        List<Study.Entry> line = Study.queue(List.of(new Study.Source("x", cloze)), now, today, 20, 200);
        StudySession session = new StudySession(line, new Fsrs(0.9), UTC);
        assertEquals("c1", session.current().item().key());
        assertEquals(1, session.position());
        assertEquals(2, session.total());
        Map<Answer, String> waits = session.waits(now);
        assertEquals("< 1 min", waits.get(Answer.AGAIN));
        assertEquals("10 min", waits.get(Answer.GOOD));
        Study.Entry after = session.answer(Answer.GOOD, now);
        assertEquals(Phase.LEARNING, after.item().phase());
        assertEquals("c2", session.current().item().key(), "the next question, not the same one again");
        assertEquals(3, session.total(), "c1 comes back today");
        Study.Entry buried = session.bury(now);
        assertEquals(today.plusDays(1), buried.item().buried());
        assertEquals("c1", session.current().item().key());
        session.answer(Answer.EASY, now);
        assertTrue(session.finished());
        assertNull(session.current());
    }

    @Test
    void theSettingsKeepTheirLimits() {
        FlashcardSettings settings = FlashcardSettings.fromData(Map.of("scheduler", "sm2", "retention", 0.5,
                "newPerDay", 10));
        assertEquals("sm2", settings.scheduler());
        assertEquals(0.7, settings.retention());
        assertEquals(10, settings.newPerDay());
        assertEquals(200, settings.reviewsPerDay());
        assertEquals(settings, FlashcardSettings.fromData(settings.toData()));
        assertEquals(FlashcardSettings.DEFAULT, FlashcardSettings.fromData(null));
    }

    @Test
    void theScreenShowsTheQuestionThenTheAnswerAndTheKeysAnswer() throws Exception {
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Cálculo");
            LevelEditor editor = new LevelEditor(vault, track);
            Card card = editor.createCard("Cálculo com Funções de Várias Variáveis I", null);
            editor.editFlashcard(card, f -> {
                f.setMode(Mode.CLOZE);
                f.setCloze("Na derivada parcial de f(x, y) em relação a {{c1::x}}, a variável {{c2::y}} é tratada "
                        + "como {{c3::constante}}.");
            });
            Card typed = editor.createCard("Regra da cadeia", null);
            editor.editFlashcard(typed, f -> {
                f.setMode(Mode.TYPE_ANSWER);
                f.setFront("Derivada de sen(x)");
                f.setBack("cos(x)");
            });
            Instant now = Instant.now();
            List<Study.Entry> line = Study.queue(DeckBridge.sources(List.of(card, typed)), now,
                    now.atZone(UTC).toLocalDate(), 20, 200);
            StudySession session = new StudySession(line, new Fsrs(0.9), UTC);
            session.answer(Answer.GOOD, now);
            startFx();
            CompletableFuture<Void> done = new CompletableFuture<>();
            List<String> asked = new ArrayList<>();
            Platform.runLater(() -> {
                try {
                    StudyView view = new StudyView();
                    view.setActions(new StudyView.Actions() {
                        @Override
                        public void answer(Answer answer) {
                            asked.add(answer.name());
                        }

                        @Override
                        public void bury() {
                            asked.add("bury");
                        }

                        @Override
                        public void editCard() {
                            asked.add("edit");
                        }

                        @Override
                        public void end() {
                            asked.add("end");
                        }
                    });
                    Scene scene = new Scene(view, 1240, 560);
                    scene.getStylesheets().add(MainView.class.getResource("secondbrain.css").toExternalForm());
                    FlashcardProperty flashcard = card.property(FlashcardProperty.class).orElseThrow();
                    StudyView.Prompt prompt = StudyBridge.prompt(card, flashcard, session, null, root, now);
                    assertEquals("Cloze · item 2 de 3", prompt.detail());
                    assertEquals("2 de 5 hoje", prompt.progress());
                    view.show(prompt);
                    view.applyCss();
                    view.layout();
                    assertTrue(texts(view).contains("[...]"));
                    assertFalse(view.revealed());
                    key(view, KeyCode.DIGIT3);
                    assertTrue(asked.isEmpty(), "no answer before the answer is shown");
                    key(view, KeyCode.SPACE);
                    assertTrue(view.revealed());
                    view.applyCss();
                    view.layout();
                    assertEquals(4, view.lookupAll(".study-answer").size());
                    capture(view, "estudo-cloze.png");
                    key(view, KeyCode.DIGIT1);
                    key(view, KeyCode.MINUS);
                    key(view, KeyCode.ESCAPE);
                    assertEquals(List.of("AGAIN", "bury", "end"), asked);

                    StudySession alone = new StudySession(Study.queue(DeckBridge.sources(List.of(typed)), now,
                            now.atZone(UTC).toLocalDate(), 20, 200), new Fsrs(0.9), UTC);
                    view.show(StudyBridge.prompt(typed, typed.property(FlashcardProperty.class).orElseThrow(), alone,
                            null, root, now));
                    view.applyCss();
                    view.layout();
                    TextField field = (TextField) view.lookup(".study-typed");
                    field.setText("cos(y)");
                    key(field, KeyCode.DIGIT1);
                    assertEquals(3, asked.size(), "typing a digit does not answer");
                    view.reveal();
                    view.applyCss();
                    view.layout();
                    assertTrue(view.lookupAll(".study-missing").size() + view.lookupAll(".study-extra").size() > 0);
                    capture(view, "estudo-digitar.png");
                    done.complete(null);
                } catch (Throwable e) {
                    done.completeExceptionally(e);
                }
            });
            done.get(30, TimeUnit.SECONDS);
        }
    }

    private static String texts(Node view) {
        StringBuilder all = new StringBuilder();
        view.lookupAll("Text").forEach(n -> {
            if (n instanceof Text t) {
                all.append(t.getText());
            }
        });
        return all.toString();
    }

    private static void key(Node target, KeyCode code) {
        target.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, false, false, false, false));
    }

    private static void capture(Node view, String name) throws java.io.IOException {
        if (!"true".equals(System.getProperty("capture"))) {
            return;
        }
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
        javax.imageio.ImageIO.write(output, "png", folder.resolve(name).toFile());
    }

    private static void startFx() {
        try {
            Platform.startup(() -> {
            });
        } catch (IllegalStateException alreadyStarted) {
            // started by another test
        }
        Platform.setImplicitExit(false);
    }
}
