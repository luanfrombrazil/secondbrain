package io.github.luanfrombrazil.secondbrain.ui;

import javafx.application.Platform;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;

import java.util.function.Consumer;

/**
 * A name typed right where the new item will be, as "New file" in VS Code: Enter creates it,
 * Esc or a click elsewhere gives up. Nothing is created from an empty name.
 */
public final class InlineName {

    private InlineName() {
    }

    /**
     * @param prompt   the grey text of the empty field
     * @param create   receives the name, stripped, when Enter is pressed on a name
     * @param finished runs once the field is done, created or not, so the caller can take it away
     */
    public static TextField field(String prompt, Consumer<String> create, Runnable finished) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.getStyleClass().add("inline-name");
        boolean[] done = new boolean[1];
        Runnable finish = () -> {
            if (!done[0]) {
                done[0] = true;
                finished.run();
            }
        };
        field.setOnAction(e -> {
            String name = field.getText().strip();
            if (done[0]) {
                return;
            }
            if (name.isEmpty()) {
                finish.run();
                return;
            }
            done[0] = true;
            create.accept(name);
            finished.run();
        });
        field.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                e.consume();
                finish.run();
            }
        });
        field.focusedProperty().addListener((o, was, focused) -> {
            if (!focused) {
                finish.run();
            }
        });
        Platform.runLater(field::requestFocus);
        return field;
    }
}
