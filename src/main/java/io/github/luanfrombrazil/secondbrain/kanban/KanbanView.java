package io.github.luanfrombrazil.secondbrain.kanban;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.SnapshotParameters;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.util.List;
import java.util.Objects;

/**
 * The board: one column per option of the grouped property, side by side, scrolling sideways.
 * Dragging a card to another column changes its value; where it lands inside the column comes
 * from the sorting, never from where it was dropped.
 */
public final class KanbanView extends ScrollPane {

    public static final double COLUMN_WIDTH = 270;
    /** Marks a drag that carries a card, so drops from outside the board are ignored. */
    private static final String DRAG_PREFIX = "secondbrain-card:";

    private final HBox columnsBox = new HBox(12);
    private KanbanEditor editor;
    private List<KanbanColumn> columns = List.of();
    private String selected;
    private final java.util.Map<String, Node> cardNodes = new java.util.HashMap<>();

    public KanbanView() {
        columnsBox.setPadding(new Insets(14));
        columnsBox.setFillHeight(true);
        setContent(columnsBox);
        setFitToHeight(true);
        setHbarPolicy(ScrollBarPolicy.AS_NEEDED);
        setVbarPolicy(ScrollBarPolicy.NEVER);
        getStyleClass().add("kanban");
    }

    public void setEditor(KanbanEditor editor) {
        this.editor = editor;
    }

    public void show(List<KanbanColumn> newColumns) {
        columns = List.copyOf(newColumns);
        cardNodes.clear();
        columnsBox.getChildren().setAll(columns.stream().map(this::column).toList());
    }

    public List<KanbanColumn> columns() {
        return columns;
    }

    public String selectedCard() {
        return selected;
    }

    private Node column(KanbanColumn column) {
        Circle dot = new Circle(5, column.color());
        Label name = new Label(column.name());
        name.getStyleClass().add("kanban-column-name");
        Label count = new Label(String.valueOf(column.cards().size()));
        count.getStyleClass().add("label-text");
        Pane space = new Pane();
        HBox.setHgrow(space, Priority.ALWAYS);
        Button add = new Button("+");
        add.getStyleClass().add("kanban-add");
        add.setOnAction(e -> {
            if (editor != null) {
                editor.createCardIn(column.id());
            }
        });
        HBox header = new HBox(8, dot, name, count, space, add);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(4, 4, 8, 6));

        VBox cards = new VBox(8);
        cards.setPadding(new Insets(2, 2, 12, 2));
        column.cards().forEach(card -> cards.getChildren().add(card(card)));
        ScrollPane scroll = new ScrollPane(cards);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("kanban-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        VBox box = new VBox(header, scroll);
        box.setPadding(new Insets(8));
        box.setPrefWidth(COLUMN_WIDTH);
        box.setMinWidth(COLUMN_WIDTH);
        box.getStyleClass().add("kanban-column");
        acceptDrops(box, column);
        return box;
    }

    private void acceptDrops(VBox box, KanbanColumn column) {
        box.setOnDragOver(e -> {
            String id = draggedCard(e.getDragboard());
            if (id != null && !inColumn(column, id)) {
                e.acceptTransferModes(TransferMode.MOVE);
            }
            e.consume();
        });
        box.setOnDragEntered(e -> {
            String id = draggedCard(e.getDragboard());
            if (id != null && !inColumn(column, id)) {
                box.getStyleClass().add("drop-target");
            }
        });
        box.setOnDragExited(e -> box.getStyleClass().remove("drop-target"));
        box.setOnDragDropped(e -> {
            String id = draggedCard(e.getDragboard());
            boolean done = id != null && editor != null;
            if (done) {
                selected = id;
                editor.moveCard(id, column.id());
            }
            e.setDropCompleted(done);
            e.consume();
        });
    }

    private static boolean inColumn(KanbanColumn column, String cardId) {
        return column.cards().stream().anyMatch(card -> card.id().equals(cardId));
    }

    private static String draggedCard(Dragboard board) {
        return board.hasString() && board.getString().startsWith(DRAG_PREFIX)
                ? board.getString().substring(DRAG_PREFIX.length()) : null;
    }

    private Node card(KanbanCard card) {
        Region stripe = new Region();
        stripe.setMinHeight(5);
        stripe.setPrefHeight(5);
        stripe.setStyle("-fx-background-color: " + web(card.stateColor()) + "; -fx-background-radius: 8 8 0 0;");

        Label title = new Label(card.title());
        title.getStyleClass().add("kanban-card-title");
        title.setWrapText(true);
        VBox body = new VBox(6, title);
        if (!card.typeName().isEmpty()) {
            Label type = new Label(card.typeName());
            type.getStyleClass().add("label-text");
            body.getChildren().add(type);
        }
        if (card.showsProgress() || card.tasksTotal() > 0) {
            body.getChildren().add(progress(card));
        }
        body.setPadding(new Insets(8, 10, 10, 10));

        VBox node = new VBox(stripe, body);
        node.getStyleClass().add("kanban-card");
        if (card.inError()) {
            node.getStyleClass().add("in-error");
        }
        if (card.id().equals(selected)) {
            node.getStyleClass().add("selected");
        }
        cardNodes.put(card.id(), node);
        node.setOnMouseClicked(e -> {
            if (e.getButton() != MouseButton.PRIMARY || editor == null) {
                return;
            }
            select(card.id());
            if (e.getClickCount() == 2) {
                editor.openCard(card.id());
            } else {
                editor.cardSelected(card.id());
            }
        });
        node.setOnDragDetected(e -> {
            Dragboard board = node.startDragAndDrop(TransferMode.MOVE);
            ClipboardContent content = new ClipboardContent();
            content.putString(DRAG_PREFIX + card.id());
            board.setContent(content);
            SnapshotParameters parameters = new SnapshotParameters();
            parameters.setFill(Color.TRANSPARENT);
            board.setDragView(node.snapshot(parameters, null), e.getX(), e.getY());
            e.consume();
        });
        return node;
    }

    /** The bar and, when the card has tasks, the count next to it. */
    private Node progress(KanbanCard card) {
        Region track = new Region();
        track.getStyleClass().add("kanban-progress-track");
        Region fill = new Region();
        fill.getStyleClass().add("kanban-progress-fill");
        StackPane bar = new StackPane(track, fill);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setMinHeight(5);
        bar.setMaxHeight(5);
        fill.maxWidthProperty().bind(bar.widthProperty().multiply(Math.clamp(card.progress(), 0, 1)));
        HBox.setHgrow(bar, Priority.ALWAYS);
        HBox row = new HBox(8, bar);
        row.setAlignment(Pos.CENTER_LEFT);
        if (card.tasksTotal() > 0) {
            Label count = new Label(card.tasksDone() + "/" + card.tasksTotal());
            count.getStyleClass().add("label-text");
            row.getChildren().add(count);
        }
        if (!card.showsProgress()) {
            bar.setVisible(false);
        }
        return row;
    }

    private void select(String id) {
        if (!Objects.equals(id, selected)) {
            if (selected != null && cardNodes.containsKey(selected)) {
                cardNodes.get(selected).getStyleClass().remove("selected");
            }
            selected = id;
            cardNodes.get(id).getStyleClass().add("selected");
        }
    }

    private static String web(Color color) {
        return String.format("#%02x%02x%02x", Math.round(color.getRed() * 255),
                Math.round(color.getGreen() * 255), Math.round(color.getBlue() * 255));
    }
}
