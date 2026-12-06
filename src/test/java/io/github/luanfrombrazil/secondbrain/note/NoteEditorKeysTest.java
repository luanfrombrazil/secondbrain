package io.github.luanfrombrazil.secondbrain.note;

import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.stage.Stage;
import org.fxmisc.richtext.CodeArea;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The keys of the .tex editor, pressed on the editor itself. Only runs with:
 * mvn test -Dcapture=true -Dtest=NoteEditorKeysTest -DargLine=-Dglass.platform=Headless
 */
@EnabledIfSystemProperty(named = "capture", matches = "true")
class NoteEditorKeysTest {

    private static final String LONG = "Uma linha bem longa que não cabe na largura do editor e por isso continua embaixo, "
            + "quebrada só na tela, sem nenhuma quebra de verdade no texto da nota, que segue igual.";

    @TempDir
    Path root;

    @Test
    void aLongLineGoesOnBelowWithoutBreakingTheText() throws Exception {
        // The note gets \begin{document} and \end{document} around it: the long line is the second.
        run(LONG + "\nsegunda", pane -> {
            CodeArea code = pane.area();
            check(code.isWrapText(), "the editor does not wrap");
            check(code.getParagraphLinesCount(1) > 1, "the long line is not seen in pieces");
            check(code.getParagraphs().size() == 4, "the text changed");
            // Home and End: first the piece seen, then the real line.
            code.moveTo(1, LONG.length() - 3);
            press(code, KeyCode.HOME, false);
            int pieceStart = code.getCaretColumn();
            check(pieceStart > 0 && code.getCurrentParagraph() == 1, "Home did not stop at the piece: " + pieceStart);
            press(code, KeyCode.HOME, false);
            check(code.getCaretColumn() == 0, "Home again did not go to the start of the line");
            press(code, KeyCode.END, false);
            int pieceEnd = code.getCaretColumn();
            check(pieceEnd < LONG.length(), "End went past the piece: " + pieceEnd);
            press(code, KeyCode.END, false);
            check(code.getCaretColumn() == LONG.length() && code.getCurrentParagraph() == 1,
                    "End again did not go to the end of the line: " + code.getCaretColumn());
            // The arrows walk the lines that are seen.
            code.moveTo(1, 0);
            press(code, KeyCode.DOWN, false);
            check(code.getCurrentParagraph() == 1 && code.getCaretColumn() > 0, "Down left the long line at once");
            press(code, KeyCode.HOME, true);
            check(code.getSelectedText().length() > 0, "Shift Home did not select");
        });
    }

    void run(String text, Consumer<NoteEditorPane> script) throws Exception {
        Path tex = root.resolve("Nota.tex");
        Files.writeString(tex, text);
        CompletableFuture<Void> done = new CompletableFuture<>();
        try {
            Platform.startup(() -> {
            });
        } catch (IllegalStateException alreadyStarted) {
            // started by another test
        }
        Platform.setImplicitExit(false);
        Platform.runLater(() -> {
            Stage stage = new Stage();
            try {
                NoteEditorPane pane = new NoteEditorPane(() -> tex, root.resolve("cache"),
                        () -> "\\documentclass{article}", () -> "Nota", List::of, () -> {
                });
                Scene scene = new Scene(pane, 1000, 600);
                scene.getStylesheets().add(getClass().getResource(
                        "/io/github/luanfrombrazil/secondbrain/app/secondbrain.css").toExternalForm());
                stage.setScene(scene);
                stage.show();
                pane.applyCss();
                pane.layout();
                javafx.animation.PauseTransition wait = new javafx.animation.PauseTransition(javafx.util.Duration.millis(300));
                wait.setOnFinished(f -> {
                    try {
                        script.accept(pane);
                        done.complete(null);
                    } catch (Throwable e) {
                        done.completeExceptionally(e);
                    } finally {
                        stage.close();
                    }
                });
                wait.play();
            } catch (Throwable e) {
                done.completeExceptionally(e);
                stage.close();
            }
        });
        done.get(60, TimeUnit.SECONDS);
    }

    static void press(CodeArea code, KeyCode key, boolean shift) {
        press(code, key, shift, false);
    }

    static void press(CodeArea code, KeyCode key, boolean shift, boolean shortcut) {
        Event.fireEvent(code, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", key, shift, shortcut, false, false));
        code.layout();
    }

    static void type(CodeArea code, String text) {
        for (char c : text.toCharArray()) {
            String s = String.valueOf(c);
            Event.fireEvent(code, new KeyEvent(KeyEvent.KEY_TYPED, s, "", KeyCode.UNDEFINED, false, false, false, false));
        }
        code.layout();
    }

    static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }
}
