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

    @Test
    void theIndentFollowsTheEnvironments() throws Exception {
        run("texto", pane -> {
            CodeArea code = pane.area();
            code.replaceText("\\begin{document}\ntexto\n\\end{itemize}\n\\end{document}");
            code.moveTo(1, 5);
            press(code, KeyCode.ENTER, false);
            type(code, "\\begin{itemize}");
            press(code, KeyCode.ENTER, false);
            type(code, "\\item um");
            press(code, KeyCode.ENTER, false);
            check(code.getText(code.getCurrentParagraph()).equals("  \\item "), "the item is not nested: "
                    + code.getText(code.getCurrentParagraph()));
            press(code, KeyCode.ENTER, false);
            check(code.getText().contains("  \\item um\n\\end{itemize}\n"), "the empty item did not leave the list:\n"
                    + code.getText());
            // An \end typed deeper than its \begin goes back under it.
            code.replaceText("\\begin{document}\n\\begin{itemize}\n  \\item a\n  \n\\end{document}");
            code.moveTo(3, 2);
            type(code, "\\end{itemize}");
            waitForLater();
            check(code.getText(3).equals("\\end{itemize}"), "the \\end did not go under its \\begin: " + code.getText(3));
            // Tab and Shift Tab on the selected lines, each one step of undo.
            code.selectRange(code.getAbsolutePosition(1, 0), code.getAbsolutePosition(3, 3));
            press(code, KeyCode.TAB, false);
            check(code.getText(1).equals("  \\begin{itemize}") && code.getText(2).equals("    \\item a"),
                    "Tab did not move the lines in:\n" + code.getText());
            press(code, KeyCode.TAB, true);
            check(code.getText(1).equals("\\begin{itemize}") && code.getText(2).equals("  \\item a"),
                    "Shift Tab did not move the lines out:\n" + code.getText());
            code.undo();
            check(code.getText(1).equals("  \\begin{itemize}"), "the undo of Shift Tab is not one step");
            // Ctrl Shift F nests the whole note.
            code.replaceText("\\begin{document}\n\\begin{itemize}\n\\item a\n      \\end{itemize}\n\\end{document}");
            press(code, KeyCode.F, true, true);
            check(code.getText().equals("\\begin{document}\n\\begin{itemize}\n  \\item a\n\\end{itemize}\n\\end{document}"),
                    "Ctrl Shift F did not nest the note:\n" + code.getText());
        });
    }

    @Test
    void theListCompletesWhatIsTyped() throws Exception {
        run("texto", pane -> {
            CodeArea code = pane.area();
            TexCompleter completer = pane.completer();
            code.replaceText("\\begin{document}\n\\label{eq:um}\n\n\\end{document}");
            code.moveTo(2, 0);
            code.requestFocus();
            type(code, "$\\fra");
            waitForLater();
            check(completer.showing(), "the list did not open");
            check(completer.entries().getFirst().name().equals("\\frac"), "\\frac is not first: " + completer.entries());
            press(code, KeyCode.ENTER, false);
            check(!completer.showing(), "the list stayed open");
            type(code, "1");
            press(code, KeyCode.TAB, false);
            type(code, "2");
            check(code.getText(2).equals("$\\frac{1}{2}"), "the fields were not filled: " + code.getText(2));
            code.undo();
            code.undo();
            code.undo();
            // Escape closes; a space closes too.
            type(code, " \\sec");
            waitForLater();
            check(completer.showing(), "the list did not open again");
            press(code, KeyCode.ESCAPE, false);
            check(!completer.showing(), "Esc did not close the list");
            type(code, "t");
            waitForLater();
            check(completer.showing(), "typing did not open the list again");
            type(code, " ");
            waitForLater();
            check(!completer.showing(), "a space did not close the list");
            // An environment, complete, and a label of the note.
            code.replaceText(code.getAbsolutePosition(2, 0), code.getAbsolutePosition(2, code.getParagraph(2).length()), "");
            code.moveTo(2, 0);
            type(code, "\\begin{enu");
            waitForLater();
            press(code, KeyCode.TAB, false);
            check(code.getText().contains("\\begin{enumerate}\n  \\item \n\\end{enumerate}")
                    && code.getText(code.getCurrentParagraph()).equals("  \\item "), "the environment is not whole:\n"
                    + code.getText());
            type(code, "ver \\ref{");
            waitForLater();
            check(completer.showing() && completer.entries().getFirst().name().equals("eq:um"), "no label to pick");
            press(code, KeyCode.ENTER, false);
            check(code.getText(code.getCurrentParagraph()).equals("  \\item ver \\ref{eq:um}"), "the label was not written: "
                    + code.getText(code.getCurrentParagraph()));
        });
    }

    @Test
    void droppedPicturesBecomeFigures() throws Exception {
        Path outside = Files.createDirectories(root.resolve("fora"));
        Path picture = outside.resolve("Gráfico 1.png");
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(20, 10, java.awt.image.BufferedImage.TYPE_INT_RGB),
                "png", picture.toFile());
        Files.createDirectories(root.resolve("Nota"));
        Files.writeString(root.resolve("Nota").resolve("grafico-1.png"), "já existe", java.nio.charset.StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.CREATE);
        run("um texto\nfim", pane -> {
            CodeArea code = pane.area();
            String before = code.getText();
            pane.dropPictures(List.of(picture), code.getAbsolutePosition(1, 3));
            check(code.getText(1).equals("um texto") && code.getText(2).equals("\\begin{figure}[h]"),
                    "the figure is not under the line:\n" + code.getText());
            check(code.getText().contains("{grafico-1-2.png}"), "the name taken did not get a number:\n" + code.getText());
            check(Files.exists(root.resolve("Nota").resolve("grafico-1-2.png")), "the picture was not copied");
            check(code.getText(code.getCurrentParagraph()).substring(0, code.getCaretColumn()).equals("  \\caption{"),
                    "the cursor is not in the caption");
            type(code, "Curva");
            press(code, KeyCode.TAB, false);
            check(code.getText(code.getCurrentParagraph()).substring(0, code.getCaretColumn())
                    .equals("  \\label{fig:grafico-1-2"), "Tab did not go to the label");
            code.undo();
            code.undo();
            check(code.getText().equals(before), "the drop is not one step of undo:\n" + code.getText());
        });
    }

    /** Lets what the editor left for later run. */
    static void waitForLater() {
        Object key = new Object();
        Platform.runLater(() -> Platform.exitNestedEventLoop(key, null));
        Platform.enterNestedEventLoop(key);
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
                wait.setOnFinished(f -> Platform.runLater(() -> {
                    try {
                        script.accept(pane);
                        done.complete(null);
                    } catch (Throwable e) {
                        done.completeExceptionally(e);
                    } finally {
                        stage.close();
                    }
                }));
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
