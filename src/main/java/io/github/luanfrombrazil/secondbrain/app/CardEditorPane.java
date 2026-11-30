package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.card.CardShape;
import io.github.luanfrombrazil.secondbrain.card.CardType;
import io.github.luanfrombrazil.secondbrain.card.NoteColor;
import io.github.luanfrombrazil.secondbrain.property.DateProperty;
import io.github.luanfrombrazil.secondbrain.property.ProgressProperty;
import io.github.luanfrombrazil.secondbrain.property.Property;
import io.github.luanfrombrazil.secondbrain.property.SelectionProperty;
import io.github.luanfrombrazil.secondbrain.property.StateProperty;
import io.github.luanfrombrazil.secondbrain.property.TasksProperty;
import io.github.luanfrombrazil.secondbrain.property.TextProperty;
import io.github.luanfrombrazil.secondbrain.track.Selection;
import io.github.luanfrombrazil.secondbrain.track.StateOption;
import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.ui.Icons;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The card's editor (5.8), as in the Telas v2: the state stripe and the title on top, chips for the
 * type, the state and the selections, a section for each kind of property, and at the bottom
 * Excluir card and Pronto.
 */
final class CardEditorPane extends BorderPane {

    /** What the panel asks of the main screen. */
    interface Host {
        void edited();

        void showError(IOException error);

        void close();

        void openInnerGraph(Card card);

        void openNote(Card card);

        /** Excluir card; the main screen asks nothing, since the deletion can be undone. */
        default void delete(Card card) {
        }
    }

    private interface Change {
        void run() throws IOException;
    }

    /** An entry of a combo box that may also mean "none". */
    private record Choice(String id, String name, Color color) {
        Choice(String id, String name) {
            this(id, name, null);
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** The shapes the user may give a type (D-82); deck, flashcard and file belong to the app. */
    private static final List<Choice> SHAPES = List.of(new Choice("container", "Forma: Disciplina"),
            new Choice("topic", "Forma: Assunto"), new Choice("task", "Forma: Atividade"),
            new Choice("note", "Forma: Nota"));
    /** In the order of {@link NoteColor}. */
    private static final List<String> NOTE_COLOR_NAMES = List.of("Amarelo", "Rosa", "Verde", "Azul", "Lilás");

    private static final String NONE = "—";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** The repetitions the editor offers; any other RRULE written by hand is kept as it is. */
    private static final List<Choice> REPEATS = List.of(new Choice(null, "Não repete"),
            new Choice("FREQ=DAILY", "Todo dia"), new Choice("FREQ=WEEKLY", "Toda semana"),
            new Choice("FREQ=MONTHLY", "Todo mês"), new Choice("FREQ=YEARLY", "Todo ano"));

    private final LevelEditor editor;
    private final Card card;
    private final Host host;
    private final VBox box = new VBox();
    private final Region stripe = new Region();
    private TextField titleField;

    /** A card just created: the title is ready to be typed over. */
    void focusTitle() {
        javafx.application.Platform.runLater(() -> {
            titleField.requestFocus();
            titleField.selectAll();
        });
    }

    /** The date whose fields are open for editing, or null. */
    private String editingDate;

    CardEditorPane(LevelEditor editor, Card card, Host host) {
        this.editor = editor;
        this.card = card;
        this.host = host;
        ScrollPane scroll = new ScrollPane(box);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("card-editor-scroll");
        stripe.setMinHeight(4);
        stripe.setPrefHeight(4);
        setTop(stripe);
        setCenter(scroll);
        setBottom(footer());
        setPrefWidth(320);
        setMinWidth(320);
        getStyleClass().add("card-editor");
        refresh();
    }

    Card card() {
        return card;
    }

    /** Draws everything again from the card: only the properties the card has show up. */
    void refresh() {
        box.getChildren().clear();
        Track track = editor.track();
        stripe.setStyle("-fx-background-color: " + web(TrackGraphBridge.color(track, card)) + ";");
        box.getChildren().add(header(track));
        if (card.properties().stream().anyMatch(DateProperty.class::isInstance)) {
            box.getChildren().add(datesSection());
        }
        if (card.property(TasksProperty.class).isPresent()) {
            box.getChildren().add(tasksSection());
        }
        box.getChildren().add(propertiesSection(track));
    }

    private Node header(Track track) {
        TextField title = new TextField(card.title());
        titleField = title;
        title.getStyleClass().add("card-title-field");
        commitOnEnterOrLeave(title, text -> {
            if (!text.isBlank() && !text.equals(card.title())) {
                apply(() -> editor.setTitle(card, text.strip()));
            }
        });
        HBox.setHgrow(title, Priority.ALWAYS);
        Button note = iconButton("document", "Abrir a nota");
        note.setOnAction(e -> host.openNote(card));
        Button inner = iconButton("maximize", "Grafo interno");
        inner.setOnAction(e -> host.openInnerGraph(card));
        Button close = iconButton("close", "Fechar (Esc)");
        close.setOnAction(e -> host.close());
        HBox top = new HBox(4, title, note, inner, close);
        top.setAlignment(Pos.TOP_LEFT);

        // Chips only for what the card has; the first option of a chip takes it away.
        FlowPane chips = new FlowPane(8, 8);
        if (card.typeId() != null) {
            List<Choice> types = new ArrayList<>(List.of(new Choice(null, "Remover tipo")));
            track.types().forEach(type -> types.add(new Choice(type.id(), type.name())));
            chips.getChildren().add(chip(types, card.typeId(), id -> apply(() -> editor.setType(card, id))));
            track.types().stream().filter(type -> type.id().equals(card.typeId())).findFirst().ifPresent(type -> {
                // The shape belongs to the type: changing it here changes every card of the type (D-82).
                chips.getChildren().add(chip(SHAPES, type.shape().key(),
                        key -> apply(() -> editor.setTypeShape(type.id(), CardShape.fromKey(key)))));
                if (type.shape() == CardShape.NOTE) {
                    chips.getChildren().add(notePalette());
                }
            });
        }
        if (card.property(StateProperty.class).isPresent()) {
            List<Choice> states = new ArrayList<>(List.of(new Choice(null, "Remover estado")));
            for (StateOption option : track.states()) {
                states.add(new Choice(option.id(), option.name(), Color.web(option.color())));
            }
            String state = card.property(StateProperty.class).map(StateProperty::optionId).orElse(null);
            chips.getChildren().add(chip(states, state, id -> apply(() -> editor.setState(card, id))));
        }
        for (Selection selection : track.selections()) {
            String current = selectionOf(selection);
            if (current == null) {
                continue;
            }
            List<Choice> options = new ArrayList<>(List.of(new Choice(null, "Remover " + selection.name())));
            selection.options().forEach(option ->
                    options.add(new Choice(option.id(), selection.name() + ": " + option.name())));
            chips.getChildren().add(chip(options, current,
                    id -> apply(() -> editor.setSelection(card, selection.id(), id))));
        }

        VBox header = new VBox(14, top);
        if (!chips.getChildren().isEmpty()) {
            header.getChildren().add(chips);
        }
        header.getStyleClass().add("editor-header");
        return header;
    }

    /** The note's colors and "no color", as dots; the chosen one has a ring. */
    private Node notePalette() {
        HBox palette = new HBox(2);
        palette.setAlignment(Pos.CENTER_LEFT);
        List<NoteColor> colors = new ArrayList<>(Arrays.asList(NoteColor.values()));
        colors.add(null);
        for (NoteColor color : colors) {
            Circle dot = new Circle(6, color == null ? Color.web("#9da0a8") : Color.web(color.hex()));
            if (color == card.noteColor()) {
                dot.setStroke(Color.web("#dfe1e5"));
                dot.setStrokeWidth(2);
            }
            Button button = new Button();
            button.setGraphic(dot);
            button.getStyleClass().add("icon-button");
            String name = color == null ? "Sem cor" : NOTE_COLOR_NAMES.get(color.ordinal());
            button.setTooltip(new Tooltip(name));
            button.setAccessibleText(name);
            button.setOnAction(e -> apply(() -> editor.setNoteColor(card, color)));
            palette.getChildren().add(button);
        }
        return palette;
    }

    private String selectionOf(Selection selection) {
        return card.properties().stream()
                .filter(p -> p instanceof SelectionProperty s && s.selectionId().equals(selection.id()))
                .map(p -> ((SelectionProperty) p).optionId()).findFirst().orElse(null);
    }

    /** Each date has a name, a day and an optional time (5.8); a click on it opens its fields. */
    private Node datesSection() {
        List<DateProperty> dates = card.properties().stream()
                .filter(DateProperty.class::isInstance).map(DateProperty.class::cast).toList();
        VBox section = section("Datas", String.valueOf(dates.size()));
        for (DateProperty date : dates) {
            Label name = new Label(date.name().isBlank() ? "Data" : date.name());
            name.getStyleClass().add("row-title");
            String when = date.day().format(DAY) + (date.time() == null ? "" : " · " + date.time())
                    + (date.recurrence() == null ? "" : " · " + repeatName(date.recurrence()));
            Label detail = new Label(when);
            detail.getStyleClass().add("row-detail");
            VBox text = new VBox(1, name, detail);
            HBox.setHgrow(text, Priority.ALWAYS);
            Button remove = removeButton(() -> apply(() -> editor.removeDate(card, date.uid())));
            HBox row = new HBox(10, Icons.icon("calendar", 16), text, remove);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("editor-row");
            row.setOnMouseClicked(e -> {
                editingDate = date.uid().equals(editingDate) ? null : date.uid();
                refresh();
            });
            section.getChildren().add(row);
            if (date.uid().equals(editingDate)) {
                section.getChildren().add(dateFields(date));
            }
        }
        Button add = addButton("Adicionar data");
        add.setOnAction(e -> {
            DateProperty date = DateProperty.onDay("Data", java.time.LocalDate.now());
            editingDate = date.uid();
            apply(() -> editor.addDate(card, date));
        });
        section.getChildren().add(add);
        return section;
    }

    private Node dateFields(DateProperty date) {
        TextField name = new TextField(date.name());
        name.setPromptText("Nome (prova, entrega...)");
        commitOnEnterOrLeave(name, text -> {
            if (!text.strip().equals(date.name())) {
                apply(() -> editor.updateDate(card, date.withName(text.strip())));
            }
        });
        DatePicker day = new DatePicker(date.day());
        day.setPrefWidth(130);
        day.setOnAction(e -> {
            if (day.getValue() != null && !day.getValue().equals(date.day())) {
                apply(() -> editor.updateDate(card, date.movedTo(day.getValue())));
            }
        });
        TextField time = new TextField(date.time() == null ? "" : date.time().toString());
        time.setPromptText("hh:mm");
        time.setPrefWidth(64);
        commitOnEnterOrLeave(time, text -> {
            java.time.LocalTime parsed = parseTime(text);
            if (text.isBlank() ? date.time() != null : parsed != null && !parsed.equals(date.time())) {
                apply(() -> editor.updateDate(card, date.withTime(text.isBlank() ? null : parsed)));
            }
        });
        List<Choice> repeats = new ArrayList<>(REPEATS);
        if (date.recurrence() != null && repeats.stream().noneMatch(c -> date.recurrence().equals(c.id()))) {
            repeats.add(new Choice(date.recurrence(), date.recurrence()));
        }
        ComboBox<Choice> repeat = combo(repeats, date.recurrence(),
                rule -> apply(() -> editor.updateDate(card, date.withRecurrence(rule))));
        HBox when = new HBox(6, day, time);
        when.setAlignment(Pos.CENTER_LEFT);
        VBox fields = new VBox(6, name, when, repeat);
        fields.getStyleClass().add("date-fields");
        return fields;
    }

    private static String repeatName(String rule) {
        return REPEATS.stream().filter(c -> rule.equals(c.id())).map(Choice::name).findFirst().orElse(rule);
    }

    /** "14:00", "14h", "9:30" or "9"; null when it is not a time. */
    static java.time.LocalTime parseTime(String text) {
        String clean = text.strip().toLowerCase(java.util.Locale.ROOT).replace('h', ':');
        if (clean.endsWith(":")) {
            clean = clean.substring(0, clean.length() - 1);
        }
        try {
            String[] parts = clean.split(":");
            int hour = Integer.parseInt(parts[0]);
            int minute = parts.length > 1 && !parts[1].isEmpty() ? Integer.parseInt(parts[1]) : 0;
            return java.time.LocalTime.of(hour, minute);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private Node tasksSection() {
        List<TasksProperty.Task> tasks = card.property(TasksProperty.class).map(TasksProperty::tasks).orElse(List.of());
        long done = tasks.stream().filter(TasksProperty.Task::done).count();
        VBox section = section("Tarefas", tasks.isEmpty() ? "" : done + "/" + tasks.size());
        Button dropTasks = iconButton("trash", "Tirar as tarefas do card");
        dropTasks.getStyleClass().add("section-add");
        dropTasks.setOnAction(e -> apply(() -> editor.removeAll(card, TasksProperty.class)));
        ((HBox) section.getChildren().getFirst()).getChildren().add(dropTasks);
        if (!tasks.isEmpty()) {
            // The bar of the header, as in the screens.
            HBox head = (HBox) section.getChildren().getFirst();
            head.getChildren().add(head.getChildren().size() - 1, progressBar((double) done / tasks.size()));
        }
        for (int i = 0; i < tasks.size(); i++) {
            int index = i;
            CheckBox task = new CheckBox(tasks.get(i).text());
            task.setSelected(tasks.get(i).done());
            if (tasks.get(i).done()) {
                task.getStyleClass().add("task-done");
            }
            task.setOnAction(e -> apply(() -> editor.setTaskDone(card, index, task.isSelected())));
            task.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(task, Priority.ALWAYS);
            HBox row = new HBox(8, Icons.icon("handle", 14, Color.web("#7a7e86")), task,
                    removeButton(() -> apply(() -> editor.removeTask(card, index))));
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("editor-row");
            section.getChildren().add(row);
        }
        section.getChildren().add(addField("Adicionar tarefa", text -> apply(() -> editor.addTask(card, text))));
        CheckBox progress = new CheckBox("Mostrar a barra de progresso no card");
        progress.getStyleClass().add("subtle-check");
        progress.setSelected(card.property(ProgressProperty.class).isPresent());
        progress.setOnAction(e -> apply(() -> editor.setProgressShown(card, progress.isSelected())));
        section.getChildren().add(progress);
        return section;
    }

    /**
     * The + of Propriedades is the one way to give the card something new (5.8): a type, the
     * state, tasks, a date, a selection, a text or the progress bar. Each kind shows once added.
     */
    private Node propertiesSection(Track track) {
        List<TextProperty> texts = card.properties().stream()
                .filter(TextProperty.class::isInstance).map(TextProperty.class::cast).toList();
        VBox section = section("Propriedades", "");
        HBox head = (HBox) section.getChildren().getFirst();
        Button add = iconButton("plus", "Adicionar propriedade");
        add.getStyleClass().add("section-add");
        add.setOnAction(e -> {
            javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
            menu.getItems().setAll(propertyChoices(track));
            menu.show(add, javafx.geometry.Side.BOTTOM, 0, 4);
        });
        head.getChildren().add(add);
        for (TextProperty text : texts) {
            Label name = new Label(text.name());
            name.getStyleClass().add("row-detail");
            TextField value = new TextField(text.value());
            value.setPromptText("Valor");
            value.getStyleClass().add("inline-field");
            commitOnEnterOrLeave(value, entered -> {
                if (!entered.equals(text.value())) {
                    apply(() -> editor.setTextValue(card, text, entered));
                }
            });
            VBox column = new VBox(1, name, value);
            HBox.setHgrow(column, Priority.ALWAYS);
            HBox row = new HBox(10, Icons.icon("document", 16), column,
                    removeButton(() -> apply(() -> editor.removeProperty(card, text))));
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("editor-row");
            section.getChildren().add(row);
        }
        if (texts.isEmpty()) {
            Label hint = new Label("Use o + para dar ao card tipo, tarefas, datas, seleções ou textos.");
            hint.setWrapText(true);
            hint.getStyleClass().add("row-detail");
            section.getChildren().add(hint);
        }
        return section;
    }

    /** The kinds the + offers; what the card already has is left out, and dates can repeat. */
    private List<javafx.scene.control.MenuItem> propertyChoices(Track track) {
        List<javafx.scene.control.MenuItem> items = new ArrayList<>();
        if (card.typeId() == null) {
            javafx.scene.control.Menu type = new javafx.scene.control.Menu("Tipo");
            for (CardType option : track.types()) {
                javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem(option.name());
                item.setOnAction(e -> apply(() -> editor.setType(card, option.id())));
                type.getItems().add(item);
            }
            javafx.scene.control.MenuItem newType = new javafx.scene.control.MenuItem("Novo tipo…");
            newType.setOnAction(e -> ask("Novo tipo", "Nome do tipo:").ifPresent(name -> apply(() -> {
                CardType created = editor.createType(name);
                editor.setType(card, created.id());
            })));
            type.getItems().add(newType);
            items.add(type);
        }
        if (card.property(StateProperty.class).isEmpty() && !track.states().isEmpty()) {
            javafx.scene.control.MenuItem state = new javafx.scene.control.MenuItem("Estado");
            state.setOnAction(e -> apply(() -> editor.setState(card,
                    track.firstOption(StateOption.Category.AVAILABLE).orElse(track.states().getFirst()).id())));
            items.add(state);
        }
        if (card.property(TasksProperty.class).isEmpty()) {
            javafx.scene.control.MenuItem tasks = new javafx.scene.control.MenuItem("Tarefas");
            tasks.setOnAction(e -> apply(() -> editor.addTasks(card)));
            items.add(tasks);
        }
        javafx.scene.control.MenuItem date = new javafx.scene.control.MenuItem("Data");
        date.setOnAction(e -> {
            DateProperty created = DateProperty.onDay("Data", java.time.LocalDate.now());
            editingDate = created.uid();
            apply(() -> editor.addDate(card, created));
        });
        items.add(date);
        javafx.scene.control.Menu selection = new javafx.scene.control.Menu("Seleção");
        for (Selection option : track.selections()) {
            if (selectionOf(option) == null && !option.options().isEmpty()) {
                javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem(option.name());
                item.setOnAction(e -> apply(() ->
                        editor.setSelection(card, option.id(), option.options().getFirst().id())));
                selection.getItems().add(item);
            }
        }
        javafx.scene.control.MenuItem newSelection = new javafx.scene.control.MenuItem("Nova seleção…");
        newSelection.setOnAction(e -> ask("Nova seleção", "Nome da seleção:").ifPresent(name ->
                ask("Nova seleção · " + name, "Opções, separadas por vírgula:").ifPresent(text -> {
                    List<String> options = Arrays.stream(text.split(","))
                            .map(String::strip).filter(s -> !s.isEmpty()).toList();
                    if (!options.isEmpty()) {
                        apply(() -> {
                            Selection created = editor.createSelection(name, options);
                            editor.setSelection(card, created.id(), created.options().getFirst().id());
                        });
                    }
                })));
        selection.getItems().add(newSelection);
        items.add(selection);
        javafx.scene.control.MenuItem text = new javafx.scene.control.MenuItem("Texto…");
        text.setOnAction(e -> ask("Novo texto", "Nome do texto (por exemplo, Professor):")
                .ifPresent(name -> apply(() -> editor.addText(card, name, ""))));
        items.add(text);
        if (card.property(TasksProperty.class).isPresent() && card.property(ProgressProperty.class).isEmpty()) {
            javafx.scene.control.MenuItem progress = new javafx.scene.control.MenuItem("Barra de progresso");
            progress.setOnAction(e -> apply(() -> editor.setProgressShown(card, true)));
            items.add(progress);
        }
        return items;
    }

    private java.util.Optional<String> ask(String title, String question) {
        javafx.scene.control.TextInputDialog dialog = new javafx.scene.control.TextInputDialog();
        dialog.setTitle(title);
        dialog.setHeaderText(null);
        dialog.setContentText(question);
        if (getScene() != null) {
            dialog.initOwner(getScene().getWindow());
            dialog.getDialogPane().getStylesheets().addAll(getScene().getStylesheets());
        }
        return dialog.showAndWait().map(String::strip).filter(s -> !s.isEmpty());
    }

    private Node footer() {
        Button delete = new Button("Excluir card", Icons.icon("trash", 14, Color.web("#e5484d")));
        delete.getStyleClass().add("danger-button");
        delete.setOnAction(e -> host.delete(card));
        Button ready = new Button("Pronto");
        ready.getStyleClass().add("primary-button");
        ready.setOnAction(e -> host.close());
        Pane space = new Pane();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox footer = new HBox(8, delete, space, ready);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("editor-footer");
        return footer;
    }

    /** A titled block with a line above it; the count sits at the right of the title. */
    private static VBox section(String title, String count) {
        Label name = new Label(title);
        name.getStyleClass().add("section-title");
        Label number = new Label(count);
        number.getStyleClass().add("progress-count");
        Pane space = new Pane();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox head = new HBox(8, name, space, number);
        head.setAlignment(Pos.CENTER_LEFT);
        VBox section = new VBox(4, head);
        section.getStyleClass().add("editor-section");
        return section;
    }

    private static Node progressBar(double value) {
        Region track = new Region();
        track.getStyleClass().add("kanban-progress-track");
        Region fill = new Region();
        fill.getStyleClass().add("kanban-progress-fill");
        StackPane bar = new StackPane(track, fill);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPrefWidth(80);
        bar.setMaxWidth(80);
        bar.setMinHeight(4);
        bar.setMaxHeight(4);
        fill.maxWidthProperty().bind(bar.widthProperty().multiply(Math.clamp(value, 0, 1)));
        return bar;
    }

    /** A chip that opens its options; the state shows its color. */
    private ComboBox<Choice> chip(List<Choice> choices, String currentId, Consumer<String> onChange) {
        ComboBox<Choice> chip = combo(choices, currentId, onChange);
        chip.getStyleClass().add("chip");
        chip.setMaxWidth(Region.USE_PREF_SIZE);
        chip.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(Choice item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.name());
                setGraphic(empty || item == null || item.color() == null ? null : new Circle(4, item.color()));
            }
        });
        return chip;
    }

    private ComboBox<Choice> combo(List<Choice> choices, String currentId, Consumer<String> onChange) {
        ComboBox<Choice> combo = new ComboBox<>();
        combo.getItems().addAll(choices);
        combo.setValue(choices.stream().filter(c -> Objects.equals(c.id(), currentId)).findFirst()
                .orElse(choices.getFirst()));
        combo.setOnAction(e -> onChange.accept(combo.getValue().id()));
        return combo;
    }

    private static Button iconButton(String icon, String tip) {
        Button button = new Button();
        button.setGraphic(Icons.icon(icon, 16));
        button.getStyleClass().add("icon-button");
        button.setTooltip(new Tooltip(tip));
        button.setAccessibleText(tip);
        return button;
    }

    /** The × at the end of a row, shown when the mouse is over the row. */
    private static Button removeButton(Runnable remove) {
        Button button = new Button();
        button.setGraphic(Icons.icon("close", 12));
        button.getStyleClass().addAll("icon-button", "row-remove");
        button.setTooltip(new Tooltip("Remover"));
        button.setOnAction(e -> {
            remove.run();
            e.consume();
        });
        return button;
    }

    private static Button addButton(String text) {
        Button button = new Button(text, Icons.icon("plus", 14));
        button.getStyleClass().add("add-button");
        button.setMaxWidth(Double.MAX_VALUE);
        return button;
    }

    /** "+ Adicionar..." that turns into a field: Enter adds, Esc gives up. */
    private Node addField(String prompt, Consumer<String> onSubmit) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.getStyleClass().add("add-field");
        field.setOnAction(e -> {
            String text = field.getText().strip();
            if (!text.isEmpty()) {
                onSubmit.accept(text);
            }
        });
        Node plus = Icons.icon("plus", 14);
        StackPane box = new StackPane(field, plus);
        StackPane.setAlignment(plus, Pos.CENTER_LEFT);
        StackPane.setMargin(plus, new Insets(0, 0, 0, 2));
        return box;
    }

    private void commitOnEnterOrLeave(TextField field, Consumer<String> onCommit) {
        field.setOnAction(e -> onCommit.accept(field.getText()));
        field.focusedProperty().addListener((o, was, focused) -> {
            if (!focused) {
                onCommit.accept(field.getText());
            }
        });
    }

    private void apply(Change change) {
        try {
            change.run();
            host.edited();
        } catch (IOException e) {
            host.showError(e);
        }
    }

    private static String web(Color color) {
        return String.format("#%02x%02x%02x", Math.round(color.getRed() * 255),
                Math.round(color.getGreen() * 255), Math.round(color.getBlue() * 255));
    }
}
