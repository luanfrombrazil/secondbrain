package io.github.luanfrombrazil.secondbrain.list;

import javafx.collections.ListChangeListener;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * The Lista module (5.6): one line per card, with the chosen properties as columns. A click on a
 * heading sorts by it, and again inverts; the headings can be dragged to change the order.
 */
public final class CardListView extends StackPane {

    /** The column that is always there, first: the card's title. */
    public static final String TITLE = "title";
    private static final String EMPTY = "—";
    /** Titles and texts sort as they are read in Portuguese: Álgebra with the A, Cálculo before Circuitos. */
    private static final java.text.Collator WORDS = java.text.Collator.getInstance(java.util.Locale.of("pt", "BR"));

    /** A column the user may show: its key, as the rows' cells name it, and its heading. */
    public record Column(String key, String name) {
    }

    private final TableView<ListRow> table = new TableView<>();
    private ListEditor editor;
    private List<Column> available = List.of();
    /** While the list is being filled, its own changes are not the user's. */
    private boolean filling;

    public CardListView() {
        getStyleClass().add("card-list");
        table.getStyleClass().add("card-list-table");
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("Nenhum card"));
        table.setRowFactory(view -> {
            TableRow<ListRow> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (row.getItem() != null && e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2
                        && editor != null) {
                    editor.editCard(row.getItem().id());
                }
            });
            return row;
        });
        table.getSelectionModel().selectedItemProperty().addListener((o, was, now) -> {
            if (!filling && now != null && editor != null) {
                editor.cardSelected(now.id());
            }
        });
        table.setOnKeyPressed(e -> {
            ListRow selected = table.getSelectionModel().getSelectedItem();
            if (e.getCode() == KeyCode.ENTER && selected != null && editor != null) {
                editor.editCard(selected.id());
                e.consume();
            }
        });
        table.getSortOrder().addListener((ListChangeListener<TableColumn<ListRow, ?>>) change -> sortChanged());
        table.getColumns().addListener((ListChangeListener<TableColumn<ListRow, ?>>) change -> {
            if (!filling && editor != null) {
                editor.columnsChanged(shownColumns());
            }
        });
        getChildren().add(table);
    }

    public void setEditor(ListEditor editor) {
        this.editor = editor;
    }

    /**
     * Shows the rows with the columns asked for, in that order, sorted by one of them.
     *
     * @param available every column the user may show, in the order the chooser lists them
     * @param shown     the keys of the columns shown, besides the title, in order
     * @param sortBy    the key of the column it sorts by, or null to keep the rows' order
     */
    public void show(List<Column> available, List<String> shown, List<ListRow> rows, String sortBy, boolean descending) {
        filling = true;
        try {
            String selected = selectedCard();
            this.available = List.copyOf(available);
            List<TableColumn<ListRow, ?>> columns = new ArrayList<>();
            columns.add(titleColumn());
            for (String key : shown) {
                available.stream().filter(c -> c.key().equals(key)).findFirst()
                        .ifPresent(column -> columns.add(column(column)));
            }
            table.getColumns().setAll(columns);
            table.getItems().setAll(rows);
            table.getSortOrder().clear();
            columns.stream().filter(c -> Objects.equals(c.getId(), sortBy)).findFirst().ifPresent(column -> {
                column.setSortType(descending ? TableColumn.SortType.DESCENDING : TableColumn.SortType.ASCENDING);
                table.getSortOrder().add(column);
            });
            table.sort();
            if (selected != null) {
                rows.stream().filter(r -> r.id().equals(selected)).findFirst()
                        .ifPresent(r -> table.getSelectionModel().select(r));
            }
        } finally {
            filling = false;
        }
    }

    /** The card of the selected line, or null. */
    public String selectedCard() {
        ListRow row = table.getSelectionModel().getSelectedItem();
        return row == null ? null : row.id();
    }

    /** For tests and the module: the rows in the order shown. */
    public List<ListRow> shownRows() {
        return List.copyOf(table.getItems());
    }

    /** The keys of the columns shown after the title, in order. */
    public List<String> shownColumns() {
        return table.getColumns().stream().map(TableColumn::getId).filter(id -> !TITLE.equals(id)).toList();
    }

    /** Colunas: a box per column to show or hide it; the order comes from dragging the headings. */
    public void chooseColumns(Node under) {
        ContextMenu menu = new ContextMenu();
        List<String> shown = shownColumns();
        for (Column column : available) {
            CheckMenuItem item = new CheckMenuItem(column.name());
            item.setSelected(shown.contains(column.key()));
            item.setOnAction(e -> {
                List<String> next = new ArrayList<>(shownColumns());
                if (item.isSelected()) {
                    next.add(column.key());
                } else {
                    next.remove(column.key());
                }
                if (editor != null) {
                    editor.columnsChanged(next);
                }
            });
            menu.getItems().add(item);
        }
        menu.show(under, javafx.geometry.Side.BOTTOM, 0, 4);
    }

    /** Selects a line, as a click would. */
    public void select(String cardId) {
        table.getItems().stream().filter(r -> r.id().equals(cardId)).findFirst().ifPresent(row -> {
            table.getSelectionModel().select(row);
            table.scrollTo(row);
        });
    }

    @Override
    public void requestFocus() {
        table.requestFocus();
    }

    private void sortChanged() {
        if (filling || editor == null) {
            return;
        }
        if (table.getSortOrder().isEmpty()) {
            editor.sortChanged(null, false);
            return;
        }
        TableColumn<ListRow, ?> column = table.getSortOrder().getFirst();
        editor.sortChanged(column.getId(), column.getSortType() == TableColumn.SortType.DESCENDING);
    }

    private TableColumn<ListRow, ListRow> titleColumn() {
        TableColumn<ListRow, ListRow> column = new TableColumn<>("Título");
        column.setId(TITLE);
        column.setReorderable(false);
        column.setMinWidth(180);
        column.setPrefWidth(280);
        column.setCellValueFactory(data -> new javafx.beans.property.SimpleObjectProperty<>(data.getValue()));
        column.setComparator(Comparator.comparing(ListRow::title, WORDS));
        column.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(ListRow row, boolean empty) {
                super.updateItem(row, empty);
                if (empty || row == null) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                Label title = new Label(row.title());
                title.getStyleClass().add("list-title");
                HBox box = new HBox(8, new Circle(4, row.stateColor() == null ? Color.GRAY : row.stateColor()), title);
                box.setAlignment(Pos.CENTER_LEFT);
                setText(null);
                setGraphic(box);
            }
        });
        return column;
    }

    private TableColumn<ListRow, ListRow.Cell> column(Column spec) {
        TableColumn<ListRow, ListRow.Cell> column = new TableColumn<>(spec.name());
        column.setId(spec.key());
        column.setPrefWidth(150);
        column.setCellValueFactory(data -> new javafx.beans.property.SimpleObjectProperty<>(
                data.getValue().cells().get(spec.key())));
        // Empty cells go last going up; going down the table turns the whole order around.
        column.setComparator(CardListView::compareCells);
        column.setCellFactory(c -> new TableCell<>() {
            @Override
            protected void updateItem(ListRow.Cell cell, boolean empty) {
                super.updateItem(cell, empty);
                getStyleClass().remove("list-empty");
                if (empty) {
                    setText(null);
                    setGraphic(null);
                    return;
                }
                if (cell == null || cell.text() == null || cell.text().isBlank()) {
                    setText(EMPTY);
                    setGraphic(null);
                    getStyleClass().add("list-empty");
                    return;
                }
                setText(cell.text());
                setGraphic(cell.color() == null ? null : new Circle(4, cell.color()));
            }
        });
        return column;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int compareCells(ListRow.Cell a, ListRow.Cell b) {
        Comparable left = a == null ? null : a.order();
        Comparable right = b == null ? null : b.order();
        if (left == null || right == null) {
            return left == right ? 0 : left == null ? 1 : -1;
        }
        if (left instanceof String a1 && right instanceof String b1) {
            return WORDS.compare(a1, b1);
        }
        if (!left.getClass().equals(right.getClass())) {
            return left.toString().compareTo(right.toString());
        }
        return left.compareTo(right);
    }
}
