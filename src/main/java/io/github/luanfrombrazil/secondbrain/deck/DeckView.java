package io.github.luanfrombrazil.secondbrain.deck;

import io.github.luanfrombrazil.secondbrain.ui.Icons;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.util.List;
import java.util.function.Consumer;

/**
 * Baralho (5.11): as the kanban, only the cards of the open level that have a flashcard, in a
 * column per phase (Novo, Aprendendo, Revisão, Reaprendendo). On top, how many are due today and
 * Estudar. The track is not a deck: it only holds the cards.
 */
public final class DeckView extends BorderPane {

    public static final double COLUMN_WIDTH = 264;

    /** A card of the deck as its column shows it. */
    public record Item(String cardId, String title, Color stateColor, String mode, String due) {
    }

    /** A column: the phase, its color and its cards. */
    public record Column(String name, Color color, int count, List<Item> items) {
    }

    /** What the board shows: today's counts and the columns. */
    public record Board(int fresh, int learning, int review, List<Column> columns) {

        public int total() {
            return fresh + learning + review;
        }
    }

    /** What the board asks the app to do. */
    public interface Actions {
        void study();

        void studyCard(String cardId);

        void openCard(String cardId);

        void selectCard(String cardId);
    }

    private final HBox counts = new HBox(8);
    private final Button study = new Button();
    private final HBox columnsBox = new HBox(16);
    private Actions actions;
    private String selected;
    private final StudyView session = new StudyView();
    private Node boardTop;
    private Node boardCenter;

    public DeckView() {
        getStyleClass().add("deck");
        Label today = new Label("Para hoje");
        today.getStyleClass().add("deck-today");
        counts.setAlignment(Pos.CENTER_LEFT);
        study.getStyleClass().add("deck-study");
        study.setOnAction(e -> {
            if (actions != null) {
                actions.study();
            }
        });
        Pane space = new Pane();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox top = new HBox(12, today, counts, space, study);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(24, 24, 4, 24));
        setTop(top);
        columnsBox.setPadding(new Insets(16, 24, 24, 24));
        columnsBox.setFillHeight(false);
        columnsBox.setAlignment(Pos.TOP_LEFT);
        ScrollPane scroll = new ScrollPane(columnsBox);
        scroll.getStyleClass().add("kanban");
        setCenter(scroll);
        boardTop = top;
        boardCenter = scroll;
    }

    /** The study session, which takes the place of the board while it lasts. */
    public StudyView session() {
        return session;
    }

    public boolean studying() {
        return getCenter() == session;
    }

    public void openSession() {
        setTop(null);
        setCenter(session);
        session.requestFocus();
    }

    public void closeSession() {
        setTop(boardTop);
        setCenter(boardCenter);
    }

    public void setActions(Actions actions) {
        this.actions = actions;
    }

    public void show(Board board) {
        counts.getChildren().setAll(chip(board.fresh() + (board.fresh() == 1 ? " novo" : " novos"), "#3574f0"),
                chip(board.learning() + " aprendendo", "#b07d12"),
                chip(board.review() + (board.review() == 1 ? " revisão" : " revisões"), "#3a8f5c"));
        study.setText("Estudar · " + board.total());
        study.setDisable(board.total() == 0);
        columnsBox.getChildren().setAll(board.columns().stream().map(this::column).toList());
    }

    private static Node chip(String text, String color) {
        Label label = new Label(text, new Circle(3.5, Color.web(color)));
        label.setGraphicTextGap(7);
        label.getStyleClass().add("deck-count");
        return label;
    }

    private Node column(Column column) {
        Circle dot = new Circle(5, column.color());
        Label name = new Label(column.name());
        name.getStyleClass().add("kanban-column-name");
        Label count = new Label(String.valueOf(column.count()));
        count.getStyleClass().add("label-text");
        Pane space = new Pane();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox header = new HBox(8, dot, name, count, space);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(0, 0, 6, 4));
        VBox cards = new VBox(10);
        column.items().forEach(item -> cards.getChildren().add(card(item)));
        VBox box = new VBox(8, header, cards);
        box.setPadding(new Insets(10, 8, 10, 8));
        box.setMaxHeight(Region.USE_PREF_SIZE);
        box.setPrefWidth(COLUMN_WIDTH);
        box.setMinWidth(COLUMN_WIDTH);
        box.getStyleClass().add("kanban-column");
        return box;
    }

    /** A card with its pile of flashcards behind, as a deck. */
    private Node card(Item item) {
        Region tab = new Region();
        tab.getStyleClass().add("deck-tab");
        tab.setStyle("-fx-background-color: " + web(item.stateColor()) + ";");
        tab.setMaxWidth(92);
        tab.setPrefHeight(6);
        Label title = new Label(item.title());
        title.getStyleClass().add("kanban-card-title");
        title.setWrapText(true);
        Label mode = new Label(item.mode(), Icons.icon("course", 13));
        mode.getStyleClass().add("card-meta");
        mode.setGraphicTextGap(6);
        Label due = new Label(item.due(), Icons.icon("calendar", 12));
        due.getStyleClass().addAll("card-meta", "date-chip");
        due.setGraphicTextGap(5);
        HBox meta = new HBox(10, mode, due);
        meta.setAlignment(Pos.CENTER_LEFT);
        VBox body = new VBox(8, title, meta);
        body.setPadding(new Insets(9, 12, 10, 12));
        body.getStyleClass().add("deck-card");
        if (item.cardId().equals(selected)) {
            body.getStyleClass().add("selected");
        }
        Region back1 = new Region();
        back1.getStyleClass().add("deck-card-behind");
        Region back2 = new Region();
        back2.getStyleClass().add("deck-card-behind");
        StackPane pile = new StackPane(back2, back1, body);
        StackPane.setMargin(back2, new Insets(6, 0, 0, 6));
        StackPane.setMargin(back1, new Insets(3, 3, 3, 3));
        StackPane.setMargin(body, new Insets(0, 6, 6, 0));
        VBox node = new VBox(-2, tab, pile);
        VBox.setMargin(tab, new Insets(0, 0, 0, 10));
        node.getStyleClass().add("deck-item");
        node.setOnMouseClicked(e -> {
            if (e.getButton() != MouseButton.PRIMARY || actions == null) {
                return;
            }
            selected = item.cardId();
            if (e.getClickCount() == 2) {
                actions.openCard(item.cardId());
            } else {
                actions.selectCard(item.cardId());
            }
        });
        node.setOnContextMenuRequested(e -> {
            if (actions == null) {
                return;
            }
            MenuItem only = new MenuItem("Estudar este card");
            only.setOnAction(a -> actions.studyCard(item.cardId()));
            MenuItem open = new MenuItem("Editar card");
            open.setOnAction(a -> actions.openCard(item.cardId()));
            new ContextMenu(only, open).show(node, e.getScreenX(), e.getScreenY());
            e.consume();
        });
        return node;
    }

    /** For tests: the button Estudar. */
    public Button studyButton() {
        return study;
    }

    private static String web(Color color) {
        return String.format("#%02x%02x%02x", Math.round(color.getRed() * 255), Math.round(color.getGreen() * 255),
                Math.round(color.getBlue() * 255));
    }
}
