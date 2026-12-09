package io.github.luanfrombrazil.secondbrain.deck;

import io.github.luanfrombrazil.secondbrain.flashcard.Answer;
import io.github.luanfrombrazil.secondbrain.flashcard.TypedAnswer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

import java.util.List;
import java.util.Map;

/**
 * The study session (5.11, Figma 142:14222): the question, Mostrar resposta (Espaço), then the
 * answer under it and the four buttons with how long each sends the question away (1 to 4).
 * Below, Sepultar até amanhã (-), Editar card and Encerrar sessão (Esc).
 */
public final class StudyView extends StackPane {

    public static final double WIDTH = 680;

    /** A piece of a text; marked when it is what is asked. */
    public record Piece(String text, boolean marked) {
    }

    /** An area of the picture, in fractions of its size. */
    public record Area(double x, double y, double width, double height) {
    }

    /** The picture of an occlusion: the areas and which one is asked. */
    public record Picture(String url, List<Area> areas, int asked) {
    }

    /**
     * What one question shows.
     *
     * @param title    the card
     * @param detail   the mode, and the item among those of the card
     * @param progress "5 de 23 hoje"
     * @param expected the answer to type, or null when nothing is typed
     */
    public record Prompt(String title, String detail, String progress, List<Piece> question, List<Piece> answer,
                         Picture picture, String expected, Map<Answer, String> waits) {
    }

    /** What the session asks the app to do. */
    public interface Actions {
        void answer(Answer answer);

        void bury();

        void editCard();

        void end();
    }

    private final Label title = new Label();
    private final Label detail = new Label();
    private final Label progress = new Label();
    private final VBox box = new VBox(16);
    private final HBox bottom = new HBox(10);
    private final TextField typed = new TextField();
    private Actions actions;
    private Prompt prompt;
    private boolean revealed;

    public StudyView() {
        getStyleClass().add("study");
        setFocusTraversable(true);
        title.getStyleClass().add("study-title");
        detail.getStyleClass().add("study-detail");
        progress.getStyleClass().add("study-detail");
        Pane space = new Pane();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox header = new HBox(10, title, detail, space, progress);
        header.setAlignment(Pos.BASELINE_LEFT);
        box.getStyleClass().add("study-box");
        box.setPadding(new Insets(24, 28, 24, 28));
        typed.getStyleClass().add("study-typed");
        typed.setOnAction(e -> reveal());
        Hyperlink bury = link("Sepultar até amanhã", "-", () -> actions.bury());
        Hyperlink edit = link("Editar card", null, () -> actions.editCard());
        Hyperlink end = link("Encerrar sessão", "Esc", () -> actions.end());
        HBox links = new HBox(14, bury, edit, end);
        links.setAlignment(Pos.CENTER);
        bottom.setAlignment(Pos.CENTER);
        VBox column = new VBox(12, header, box, bottom, links);
        column.setMaxWidth(WIDTH);
        column.setPrefWidth(WIDTH);
        column.setMaxHeight(Region.USE_PREF_SIZE);
        VBox.setMargin(bottom, new Insets(4, 0, 0, 0));
        setAlignment(Pos.TOP_CENTER);
        setPadding(new Insets(96, 24, 24, 24));
        getChildren().add(column);
        addEventFilter(KeyEvent.KEY_PRESSED, this::key);
    }

    public void setActions(Actions actions) {
        this.actions = actions;
    }

    /** Shows a question, with its answer hidden. */
    public void show(Prompt prompt) {
        this.prompt = prompt;
        this.revealed = false;
        title.setText(prompt.title());
        detail.setText(prompt.detail());
        progress.setText(prompt.progress());
        typed.clear();
        typed.setEditable(true);
        render();
        if (prompt.expected() != null) {
            typed.requestFocus();
        } else {
            requestFocus();
        }
    }

    public boolean revealed() {
        return revealed;
    }

    /** Mostrar resposta. */
    public void reveal() {
        if (prompt == null || revealed) {
            return;
        }
        revealed = true;
        typed.setEditable(false);
        render();
        requestFocus();
    }

    private void render() {
        box.getChildren().clear();
        if (prompt.picture() != null) {
            box.getChildren().add(picture(prompt.picture(), revealed));
        }
        if (!prompt.question().isEmpty()) {
            box.getChildren().add(flow(prompt.question(), "study-text"));
        }
        if (prompt.expected() != null) {
            box.getChildren().add(typed);
        }
        if (revealed) {
            Region line = new Region();
            line.getStyleClass().add("study-line");
            box.getChildren().add(line);
            if (prompt.expected() != null) {
                box.getChildren().add(comparison(typed.getText(), prompt.expected()));
            }
            if (!prompt.answer().isEmpty()) {
                box.getChildren().add(flow(prompt.answer(), "study-text"));
            }
            bottom.getChildren().setAll(java.util.Arrays.stream(Answer.values()).map(this::answerButton).toList());
        } else {
            Button show = new Button("Mostrar resposta");
            show.getStyleClass().add("study-show");
            Label key = new Label("Espaço");
            key.getStyleClass().add("study-key");
            show.setGraphic(key);
            show.setContentDisplay(javafx.scene.control.ContentDisplay.RIGHT);
            show.setGraphicTextGap(10);
            show.setOnAction(e -> reveal());
            show.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(show, Priority.ALWAYS);
            bottom.getChildren().setAll(show);
        }
    }

    private Node answerButton(Answer answer) {
        Label wait = new Label(prompt.waits().getOrDefault(answer, ""));
        wait.getStyleClass().add("study-wait");
        Label name = new Label(answer.label());
        name.getStyleClass().addAll("study-answer-name", "study-" + answer.name().toLowerCase(java.util.Locale.ROOT));
        Label key = new Label(String.valueOf(answer.grade()));
        key.getStyleClass().add("study-wait");
        VBox inside = new VBox(1, wait, name, key);
        inside.setAlignment(Pos.CENTER);
        Button button = new Button(null, inside);
        button.getStyleClass().add("study-answer");
        button.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(button, Priority.ALWAYS);
        button.setOnAction(e -> actions.answer(answer));
        return button;
    }

    private static TextFlow flow(List<Piece> pieces, String style) {
        TextFlow flow = new TextFlow();
        for (Piece piece : pieces) {
            Text text = new Text(piece.text());
            text.getStyleClass().addAll(style, piece.marked() ? "study-marked" : "study-plain");
            flow.getChildren().add(text);
        }
        return flow;
    }

    private static TextFlow comparison(String typed, String expected) {
        TextFlow flow = new TextFlow();
        if (TypedAnswer.right(typed, expected)) {
            Text right = new Text(expected.strip());
            right.getStyleClass().addAll("study-text", "study-same");
            flow.getChildren().add(right);
            return flow;
        }
        if (typed != null && !typed.isBlank()) {
            for (TypedAnswer.Piece piece : TypedAnswer.compare(typed, expected)) {
                Text text = new Text(piece.text());
                text.getStyleClass().addAll("study-text", switch (piece.kind()) {
                    case SAME -> "study-same";
                    case MISSING -> "study-missing";
                    case EXTRA -> "study-extra";
                });
                flow.getChildren().add(text);
            }
            flow.getChildren().add(new Text("\n"));
        }
        Text text = new Text(expected.strip());
        text.getStyleClass().addAll("study-text", "study-plain");
        flow.getChildren().add(text);
        return flow;
    }

    private static Node picture(Picture picture, boolean revealed) {
        Image image = new Image(picture.url(), WIDTH - 56, 360, true, true);
        ImageView view = new ImageView(image);
        Pane areas = new Pane();
        double w = image.getWidth();
        double h = image.getHeight();
        for (int i = 0; i < picture.areas().size(); i++) {
            Area area = picture.areas().get(i);
            boolean asked = i == picture.asked();
            if (asked && revealed) {
                Region frame = new Region();
                frame.getStyleClass().add("study-area-shown");
                place(frame, area, w, h);
                areas.getChildren().add(frame);
                continue;
            }
            Region cover = new Region();
            cover.getStyleClass().add(asked ? "study-area-asked" : "study-area");
            place(cover, area, w, h);
            areas.getChildren().add(cover);
        }
        StackPane stack = new StackPane(view, areas);
        stack.setMaxSize(w, h);
        stack.setAlignment(Pos.TOP_LEFT);
        return stack;
    }

    private static void place(Region region, Area area, double w, double h) {
        region.relocate(area.x() * w, area.y() * h);
        region.resize(area.width() * w, area.height() * h);
        region.setPrefSize(area.width() * w, area.height() * h);
        region.setManaged(false);
    }

    private Hyperlink link(String text, String key, Runnable action) {
        Hyperlink link = new Hyperlink(key == null ? text : text + "  ( " + key + " )");
        link.getStyleClass().add("study-link");
        link.setFocusTraversable(false);
        link.setOnAction(e -> {
            if (actions != null) {
                action.run();
            }
        });
        return link;
    }

    private void key(KeyEvent e) {
        if (actions == null || prompt == null) {
            return;
        }
        boolean typing = typed.isFocused() && typed.isEditable();
        if (e.getCode() == KeyCode.ESCAPE) {
            actions.end();
            e.consume();
        } else if (typing) {
            return;
        } else if (!revealed && (e.getCode() == KeyCode.SPACE || e.getCode() == KeyCode.ENTER)) {
            reveal();
            e.consume();
        } else if (e.getCode() == KeyCode.MINUS || e.getCode() == KeyCode.SUBTRACT) {
            actions.bury();
            e.consume();
        } else if (revealed) {
            Answer answer = switch (e.getCode()) {
                case DIGIT1, NUMPAD1 -> Answer.AGAIN;
                case DIGIT2, NUMPAD2 -> Answer.HARD;
                case DIGIT3, NUMPAD3, SPACE, ENTER -> Answer.GOOD;
                case DIGIT4, NUMPAD4 -> Answer.EASY;
                default -> null;
            };
            if (answer != null) {
                actions.answer(answer);
                e.consume();
            }
        }
    }
}
