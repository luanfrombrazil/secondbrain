package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.graph.layout.Layout;
import io.github.luanfrombrazil.secondbrain.graph.layout.Layouts;
import io.github.luanfrombrazil.secondbrain.graph.view.GraphEditor;
import io.github.luanfrombrazil.secondbrain.graph.view.GraphView;
import io.github.luanfrombrazil.secondbrain.graph.view.ViewParameters;
import io.github.luanfrombrazil.secondbrain.graph.view.backdrop.Backdrop;
import io.github.luanfrombrazil.secondbrain.graph.view.backdrop.Backdrops;
import io.github.luanfrombrazil.secondbrain.note.NoteDocument;
import io.github.luanfrombrazil.secondbrain.note.NoteEditorPane;
import io.github.luanfrombrazil.secondbrain.note.NoteSections;
import io.github.luanfrombrazil.secondbrain.note.NoteLinks;
import io.github.luanfrombrazil.secondbrain.note.NotePaper;
import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.vault.Vault;
import io.github.luanfrombrazil.secondbrain.vault.VaultWatcher;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import io.github.luanfrombrazil.secondbrain.kanban.KanbanEditor;
import io.github.luanfrombrazil.secondbrain.calendar.CalendarEntry;
import io.github.luanfrombrazil.secondbrain.calendar.CalendarSource;
import io.github.luanfrombrazil.secondbrain.calendar.CalendarView;
import io.github.luanfrombrazil.secondbrain.kanban.KanbanView;
import javafx.scene.control.Label;
import javafx.scene.Scene;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** The main screen: explorer on the left, the graph of the open level in the middle. */
final class MainView extends BorderPane implements GraphEditor, KanbanEditor, CalendarSource {

    private static final KeyCombination UNDO = new KeyCodeCombination(KeyCode.Z, KeyCombination.SHORTCUT_DOWN);
    private static final KeyCombination REDO = new KeyCodeCombination(KeyCode.Y, KeyCombination.SHORTCUT_DOWN);
    private static final KeyCombination FIND = new KeyCodeCombination(KeyCode.F, KeyCombination.SHORTCUT_DOWN);

    /** A row of the explorer. */
    private record Entry(Track track, Card card, Card parent) {
        String label() {
            return card == null ? track.name() : card.title();
        }
    }

    private final Vault vault;
    private final List<Layout> layouts = Layouts.createAll();
    private final ViewParameters parameters = new ViewParameters();
    private final GraphView graphView = new GraphView(parameters, layouts.getFirst());
    private final Map<Track, LevelEditor> editors = new HashMap<>();
    private final TreeView<Entry> explorer = new TreeView<>();
    private final HBox path = new HBox(4);
    private final Pane overlay = new Pane();
    private final StackPane graphArea = new StackPane(graphView, overlay);
    private final BorderPane noteArea = new BorderPane();
    private final Label status = new Label();
    private static final String SHOW_INNER_CARDS = "explorerShowsInnerCards";
    private static final int MAX_GHOSTS = 4;
    private static final String FILE_DROP = "fileDrop";

    /** What to do with a file dropped on a card (D-60). */
    private enum FileDrop {
        ASK("Perguntar"), MOVE("Mover para o vault"), PATH_ONLY("Copiar caminho");

        private final String label;

        FileDrop(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private FileDrop fileDrop = FileDrop.ASK;

    private final java.util.Set<Card> openPath = new java.util.HashSet<>();
    private boolean showInnerCards;
    private Card explorerLevel;
    private LevelEditor editor;
    private final VaultWatcher watcher;
    private final java.util.Set<java.nio.file.Path> externalChanges = new java.util.HashSet<>();
    private final javafx.animation.PauseTransition externalPause =
            new javafx.animation.PauseTransition(javafx.util.Duration.millis(300));
    private CardEditorPane cardEditor;
    private NoteEditorPane noteEditor;

    // The board: another view of the same level, with its grouping and order saved per track.
    private static final String KANBAN = "kanban";
    private final KanbanView kanbanView = new KanbanView();
    private final Map<String, Map<String, Object>> kanbanChoices = new HashMap<>();
    private final ComboBox<KanbanBridge.Grouping> grouping = new ComboBox<>();
    private final ComboBox<KanbanBridge.Sort> sorting = new ComboBox<>();
    private final ToggleButton descending = new ToggleButton("↓");
    private final ToggleButton graphTab = new ToggleButton("Grafo");
    private final ToggleButton kanbanTab = new ToggleButton("Kanban");
    private final ToggleButton calendarTab = new ToggleButton("Calendário");

    // The calendar shows the dates of every track; each track can be hidden, as in "Meus calendários".
    private static final String CALENDAR_HIDDEN = "calendarHiddenTracks";
    private static final String CALENDAR_MODE = "calendarMode";
    private final CalendarView calendarView = new CalendarView();
    private final java.util.Set<String> hiddenCalendars = new java.util.HashSet<>();
    private final HBox graphTools = new HBox(8);
    private final HBox kanbanTools = new HBox(8);
    /** Set while the board's controls are filled in by code, so they do not count as the user's choice. */
    private boolean fillingKanbanTools;

    MainView(Vault vault) throws IOException {
        io.github.luanfrombrazil.secondbrain.ui.Fonts.load();
        getStyleClass().add("app-frame");
        this.vault = vault;
        Map<String, Object> saved = vault.readSettings();
        GraphSettingsWindow.apply(saved, layouts, parameters);
        showInnerCards = Boolean.TRUE.equals(saved.get(SHOW_INNER_CARDS));
        if (saved.get(FILE_DROP) instanceof String mode) {
            fileDrop = FileDrop.valueOf(mode);
        }
        if (saved.get(KANBAN) instanceof Map<?, ?> choices) {
            choices.forEach((track, choice) -> {
                if (choice instanceof Map<?, ?> values) {
                    Map<String, Object> copy = new HashMap<>();
                    values.forEach((key, value) -> copy.put(String.valueOf(key), value));
                    kanbanChoices.put(String.valueOf(track), copy);
                }
            });
        }
        if (saved.get(HIDDEN_VIEWS) instanceof List<?> views) {
            views.forEach(view -> hiddenViews.add(String.valueOf(view)));
        }
        if (saved.get(CALENDAR_HIDDEN) instanceof List<?> hidden) {
            hidden.forEach(id -> hiddenCalendars.add(String.valueOf(id)));
        }
        if ("WEEK".equals(saved.get(CALENDAR_MODE))) {
            calendarView.setMode(CalendarView.Mode.WEEK);
        }
        graphView.setEditor(this);
        kanbanView.setEditor(this);
        calendarView.setSource(this);
        calendarView.setOnModeChange(this::saveSettings);
        overlay.setPickOnBounds(false);
        // The name field of a new card closes, and nothing is created, at any click outside it:
        // the canvas never takes the focus, so losing it is not enough.
        addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, e -> {
            if (!overlay.getChildren().isEmpty() && !(e.getTarget() instanceof javafx.scene.Node node && isInside(node, overlay))) {
                overlay.getChildren().clear();
            }
        });

        setTop(topBar());
        setLeft(explorerPanel());
        setCenter(graphArea);
        // No status or warning text on screen (the interface stays minimal): what is not allowed
        // is simply not offered. Real errors still go to the log.
        status.textProperty().addListener((o, before, now) -> {
            if (now != null && now.startsWith("Erro")) {
                System.err.println(now);
            }
        });

        addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);
        externalPause.setOnFinished(e -> applyExternalChanges());
        watcher = new VaultWatcher(vault.root(), path -> javafx.application.Platform.runLater(() -> {
            externalChanges.add(path);
            externalPause.playFromStart();
        }));
        rebuildExplorer();
        if (!vault.tracks().isEmpty()) {
            openTrack(vault.tracks().getFirst());
        } else {
            status.setText("Crie uma trilha para começar.");
        }
    }

    /** For tests: whether a note and a card are open for editing. */
    boolean editingNoteWithCard() {
        return noteEditor != null && cardEditor != null && getCenter() == noteArea;
    }

    /** For tests: whether the name field of a new card is open. */
    boolean creatingCard() {
        return !overlay.getChildren().isEmpty();
    }

    TreeView<?> explorer() {
        return explorer;
    }

    GraphView graphView() {
        return graphView;
    }

    KanbanView kanbanView() {
        return kanbanView;
    }

    /** Shows the board or the graph of the open level, as the tabs do. */
    void showKanban(boolean shown) {
        showTab(shown ? kanbanTab : graphTab);
    }

    void showCalendar() {
        showTab(calendarTab);
    }

    CalendarView calendarView() {
        return calendarView;
    }

    private void showTab(ToggleButton tab) {
        tab.setSelected(true);
        graphTools.setVisible(tab == graphTab);
        graphTools.setManaged(tab == graphTab);
        kanbanTools.setVisible(tab == kanbanTab);
        kanbanTools.setManaged(tab == kanbanTab);
        if (tab == calendarTab) {
            calendarView.refresh();
        }
        // A tab chosen while writing saves the note and shows that view right away.
        if (noteEditor != null) {
            closeNoteEditor();
        }
        setCenter(viewArea());
    }

    private javafx.scene.Node viewArea() {
        if (calendarTab.isSelected()) {
            return calendarView;
        }
        return kanbanTab.isSelected() ? kanbanView : graphArea;
    }

    private HBox tabs() {
        ToggleGroup group = new ToggleGroup();
        graphTab.setToggleGroup(group);
        kanbanTab.setToggleGroup(group);
        calendarTab.setToggleGroup(group);
        graphTab.setGraphic(io.github.luanfrombrazil.secondbrain.ui.Icons.icon("graph", io.github.luanfrombrazil.secondbrain.ui.Icons.TOOLBAR));
        kanbanTab.setGraphic(io.github.luanfrombrazil.secondbrain.ui.Icons.icon("kanban", io.github.luanfrombrazil.secondbrain.ui.Icons.TOOLBAR));
        calendarTab.setGraphic(io.github.luanfrombrazil.secondbrain.ui.Icons.icon("calendar", io.github.luanfrombrazil.secondbrain.ui.Icons.TOOLBAR));
        graphTab.setSelected(true);
        // A tab cannot be unselected by clicking it again: one view is always showing.
        group.selectedToggleProperty().addListener((o, before, now) -> {
            if (now == null) {
                before.setSelected(true);
            } else {
                showTab((ToggleButton) now);
            }
        });
        tabsBox.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        tabsBox.getStyleClass().add("view-tabs");
        rebuildTabs();
        // The graph opens first, unless it was taken out of the bar.
        if (hiddenViews.contains("graph")) {
            allTabs().entrySet().stream().filter(t -> !hiddenViews.contains(t.getKey())).findFirst()
                    .ifPresent(t -> t.getValue().setSelected(true));
        }
        return tabsBox;
    }

    // The views work like a browser's tabs: an × hides one from the bar, and the + after the
    // last one shows or hides them. Hiding only cleans the bar; nothing of the view is lost.
    private static final String HIDDEN_VIEWS = "hiddenViews";
    private final HBox tabsBox = new HBox(2);
    private final java.util.Set<String> hiddenViews = new java.util.LinkedHashSet<>();

    private java.util.LinkedHashMap<String, ToggleButton> allTabs() {
        java.util.LinkedHashMap<String, ToggleButton> tabs = new java.util.LinkedHashMap<>();
        tabs.put("graph", graphTab);
        tabs.put("kanban", kanbanTab);
        tabs.put("calendar", calendarTab);
        return tabs;
    }

    private void rebuildTabs() {
        tabsBox.getChildren().clear();
        for (var tab : allTabs().entrySet()) {
            if (hiddenViews.contains(tab.getKey())) {
                continue;
            }
            Button close = new Button();
            close.setGraphic(io.github.luanfrombrazil.secondbrain.ui.Icons.icon("close", 11));
            close.getStyleClass().addAll("icon-button", "tab-close");
            close.setTooltip(new javafx.scene.control.Tooltip("Tirar " + tab.getValue().getText() + " da barra"));
            close.setOnAction(e -> setViewHidden(tab.getKey(), true));
            // The last tab in the bar has no close button: one view always stays.
            HBox holder = visibleViews().size() > 1 ? new HBox(0, tab.getValue(), close) : new HBox(0, tab.getValue());
            holder.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
            holder.getStyleClass().add("view-tab");
            // The whole tab, button and close together, carries the background, as in a browser.
            javafx.css.PseudoClass open = javafx.css.PseudoClass.getPseudoClass("open");
            holder.pseudoClassStateChanged(open, tab.getValue().isSelected());
            tab.getValue().selectedProperty().addListener((o, was, now) -> holder.pseudoClassStateChanged(open, now));
            tabsBox.getChildren().add(holder);
        }
        Button add = iconButton("plus", "Mostrar ou esconder visualizações");
        add.setOnAction(e -> {
            List<javafx.scene.control.MenuItem> items = new ArrayList<>(List.of(heading("Visualizações na barra")));
            for (var tab : allTabs().entrySet()) {
                javafx.scene.control.CheckMenuItem item = new javafx.scene.control.CheckMenuItem(tab.getValue().getText());
                item.setSelected(!hiddenViews.contains(tab.getKey()));
                // The only view left cannot be unchecked.
                item.setDisable(item.isSelected() && visibleViews().size() == 1);
                item.setOnAction(a -> setViewHidden(tab.getKey(), !item.isSelected()));
                items.add(item);
            }
            showMenu(add, items);
        });
        tabsBox.getChildren().add(add);
    }

    /** Hides a view from the bar or shows it again; the last one shown always stays. */
    void setViewHidden(String view, boolean hidden) {
        if (hidden && hiddenViews.size() >= allTabs().size() - 1) {
            rebuildTabs();
            return;
        }
        if (hidden) {
            hiddenViews.add(view);
        } else {
            hiddenViews.remove(view);
        }
        ToggleButton tab = allTabs().get(view);
        if (hidden && tab.isSelected()) {
            allTabs().entrySet().stream().filter(t -> !hiddenViews.contains(t.getKey())).findFirst()
                    .ifPresent(t -> showTab(t.getValue()));
        }
        rebuildTabs();
        saveSettings();
    }

    /** For tests: the views shown in the bar. */
    List<String> visibleViews() {
        return allTabs().keySet().stream().filter(v -> !hiddenViews.contains(v)).toList();
    }

    private void kanbanTools() {
        grouping.setConverter(named(g -> editor == null ? "" : "Agrupar por: " + g.name(editor.track())));
        grouping.setOnAction(e -> kanbanChoiceChanged());
        sorting.getItems().setAll(KanbanBridge.Sort.values());
        sorting.setConverter(named(s -> "Ordenar: " + s));
        sorting.setOnAction(e -> kanbanChoiceChanged());
        descending.setOnAction(e -> {
            descending.setText(descending.isSelected() ? "↑" : "↓");
            kanbanChoiceChanged();
        });
        // As in the screens, the board's choices sit behind icon buttons; the combos only keep the values.
        Button group = iconButton("group", "Agrupar por");
        group.setOnAction(e -> {
            ToggleGroup choices = new ToggleGroup();
            List<javafx.scene.control.MenuItem> items = new ArrayList<>(List.of(heading("Agrupar por")));
            for (KanbanBridge.Grouping option : grouping.getItems()) {
                javafx.scene.control.RadioMenuItem item = new javafx.scene.control.RadioMenuItem(option.name(editor.track()));
                item.setToggleGroup(choices);
                item.setSelected(option.equals(grouping.getValue()));
                item.setOnAction(a -> {
                    grouping.setValue(option);
                    kanbanChoiceChanged();
                });
                items.add(item);
            }
            showMenu(group, items);
        });
        Button sort = iconButton("sort", "Ordenar");
        sort.setOnAction(e -> {
            ToggleGroup by = new ToggleGroup();
            List<javafx.scene.control.MenuItem> items = new ArrayList<>(List.of(heading("Ordenar por")));
            for (KanbanBridge.Sort option : KanbanBridge.Sort.values()) {
                javafx.scene.control.RadioMenuItem item = new javafx.scene.control.RadioMenuItem(option.toString());
                item.setToggleGroup(by);
                item.setSelected(option == sorting.getValue());
                item.setOnAction(a -> {
                    sorting.setValue(option);
                    kanbanChoiceChanged();
                });
                items.add(item);
            }
            items.add(new javafx.scene.control.SeparatorMenuItem());
            ToggleGroup direction = new ToggleGroup();
            for (boolean down : new boolean[]{false, true}) {
                javafx.scene.control.RadioMenuItem item = new javafx.scene.control.RadioMenuItem(down ? "Decrescente" : "Crescente");
                item.setToggleGroup(direction);
                item.setSelected(descending.isSelected() == down);
                item.setOnAction(a -> {
                    descending.setSelected(down);
                    kanbanChoiceChanged();
                });
                items.add(item);
            }
            showMenu(sort, items);
        });
        kanbanTools.getChildren().setAll(group, sort);
        kanbanTools.setVisible(false);
        kanbanTools.setManaged(false);
    }

    private Backdrop currentBackdrop = Backdrops.DEFAULT;

    /** The menu of the bar applies the choice at once, without a combo box in between. */
    void chooseLayout(Layout layout) {
        if (layout != graphView.currentLayout()) {
            graphView.reorganize(layout);
        }
    }

    void chooseBackdrop(Backdrop backdrop) {
        currentBackdrop = backdrop;
        graphView.setBackdrop(backdrop);
    }

    /** A square button with one of the screens' icons and a tooltip. */
    static Button iconButton(String icon, String tip) {
        Button button = new Button();
        button.setGraphic(io.github.luanfrombrazil.secondbrain.ui.Icons.icon(icon,
                io.github.luanfrombrazil.secondbrain.ui.Icons.TOOLBAR));
        button.getStyleClass().add("icon-button");
        button.setTooltip(new javafx.scene.control.Tooltip(tip));
        button.setAccessibleText(tip);
        return button;
    }

    private static javafx.scene.control.MenuItem heading(String text) {
        javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem(text);
        item.setDisable(true);
        item.getStyleClass().add("menu-heading");
        return item;
    }

    private static void showMenu(Button under, List<javafx.scene.control.MenuItem> items) {
        javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
        menu.getItems().setAll(items);
        menu.show(under, javafx.geometry.Side.BOTTOM, 0, 4);
    }

    private void kanbanChoiceChanged() {
        if (fillingKanbanTools || editor == null || grouping.getValue() == null || sorting.getValue() == null) {
            return;
        }
        Map<String, Object> choice = new HashMap<>();
        choice.put("group", grouping.getValue().key());
        choice.put("sort", sorting.getValue().name());
        choice.put("descending", descending.isSelected());
        kanbanChoices.put(editor.track().id(), choice);
        saveSettings();
        showBoard();
    }

    /** Fills the board's controls with the open track's selections and its saved choice. */
    private void fillKanbanTools() {
        fillingKanbanTools = true;
        Track track = editor.track();
        Map<String, Object> choice = kanbanChoices.getOrDefault(track.id(), Map.of());
        List<KanbanBridge.Grouping> options = new ArrayList<>(List.of(KanbanBridge.Grouping.STATE));
        track.selections().forEach(s -> options.add(KanbanBridge.Grouping.selection(s.id())));
        options.add(KanbanBridge.Grouping.TYPE);
        grouping.getItems().setAll(options);
        grouping.setValue(KanbanBridge.Grouping.fromKey((String) choice.get("group"), track));
        KanbanBridge.Sort sort = KanbanBridge.Sort.TITLE;
        if (choice.get("sort") instanceof String name) {
            try {
                sort = KanbanBridge.Sort.valueOf(name);
            } catch (IllegalArgumentException unknown) {
                // keeps the title
            }
        }
        sorting.setValue(sort);
        descending.setSelected(Boolean.TRUE.equals(choice.get("descending")));
        descending.setText(descending.isSelected() ? "↑" : "↓");
        fillingKanbanTools = false;
    }

    private void showBoard() {
        kanbanView.show(KanbanBridge.build(editor.track(), editor.level(), grouping.getValue(), sorting.getValue(),
                descending.isSelected(), this::readNote));
    }

    /** A card dropped on a column takes its value, with undo; the state counts as the user's choice. */
    @Override
    public void moveCard(String cardId, String columnId) {
        Card card = cardIn(cardId);
        KanbanBridge.Grouping by = grouping.getValue();
        if (card == null || by == null) {
            return;
        }
        attempt(() -> {
            setValue(card, by, columnId);
            afterEdit();
        });
    }

    private void setValue(Card card, KanbanBridge.Grouping by, String value) throws IOException {
        switch (by.kind()) {
            case STATE -> editor.setState(card, value);
            case TYPE -> editor.setType(card, value);
            case SELECTION -> editor.setSelection(card, by.selectionId(), value);
        }
    }

    /** The + of a column, or Novo card: a card at the root of the level, already in that column. */
    @Override
    public void createCardIn(String columnId) {
        if (editor == null) {
            status.setText("Crie uma trilha antes de criar cards.");
            return;
        }
        KanbanBridge.Grouping by = grouping.getValue();
        attempt(() -> {
            Card card = editor.createCard("Novo card", null);
            if (columnId != null && by != null) {
                setValue(card, by, columnId);
            }
            afterEdit();
            showNewCard(card);
        });
    }

    private HBox topBar() {

        Button arrange = iconButton("sliders", "Disposição e fundo");
        arrange.setOnAction(e -> {
            List<javafx.scene.control.MenuItem> items = new ArrayList<>(List.of(heading("Disposição")));
            ToggleGroup layoutGroup = new ToggleGroup();
            for (Layout option : layouts) {
                javafx.scene.control.RadioMenuItem item = new javafx.scene.control.RadioMenuItem(option.name());
                item.setToggleGroup(layoutGroup);
                item.setSelected(option == graphView.currentLayout());
                item.setOnAction(a -> chooseLayout(option));
                items.add(item);
            }
            items.add(new javafx.scene.control.SeparatorMenuItem());
            items.add(heading("Fundo"));
            ToggleGroup backdropGroup = new ToggleGroup();
            for (Backdrop option : Backdrops.ALL) {
                javafx.scene.control.RadioMenuItem item = new javafx.scene.control.RadioMenuItem(option.name());
                item.setToggleGroup(backdropGroup);
                item.setSelected(option == currentBackdrop);
                item.setOnAction(a -> chooseBackdrop(option));
                items.add(item);
            }
            showMenu(arrange, items);
        });
        Button display = iconButton("eye", "Exibição");
        display.setOnAction(e -> {
            javafx.scene.control.CheckMenuItem connections = new javafx.scene.control.CheckMenuItem("Conexões");
            connections.setSelected(showsConnections);
            connections.setOnAction(a -> {
                showsConnections = connections.isSelected();
                graphView.setShowConnections(showsConnections);
            });
            javafx.scene.control.CheckMenuItem links = new javafx.scene.control.CheckMenuItem("Links");
            links.setSelected(showsLinks);
            links.setOnAction(a -> {
                showsLinks = links.isSelected();
                graphView.setShowLinks(showsLinks);
            });
            showMenu(display, List.of(heading("Exibição"), connections, links));
        });

        Button more = iconButton("more", "Mais opções");
        more.setOnAction(e -> {
            javafx.scene.control.MenuItem preamble = new javafx.scene.control.MenuItem("Preâmbulo da trilha");
            preamble.setOnAction(a -> editPreamble());
            javafx.scene.control.MenuItem settings = new javafx.scene.control.MenuItem("Configurações");
            settings.setOnAction(a -> GraphSettingsWindow.show(getScene().getWindow(), layouts, parameters,
                    this::onLayoutSetting, this::onViewSetting, explorerOption()));
            // Leaving the app is the × of the window, not an item here.
            showMenu(more, List.of(preamble, settings));
        });

        Pane space = new Pane();
        HBox.setHgrow(space, Priority.ALWAYS);
        graphTools.getChildren().setAll(arrange, display);
        graphTools.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        kanbanTools.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        path.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        kanbanTools();
        javafx.scene.layout.Region divider = new javafx.scene.layout.Region();
        divider.getStyleClass().add("bar-divider");
        HBox bar = new HBox(6, path, divider, tabs(), space, graphTools, kanbanTools, more, windowButtons());
        bar.setFillHeight(false);
        bar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        // The window buttons touch the right edge, as in Windows: no padding on that side.
        bar.setPadding(new Insets(0, 0, 0, 12));
        bar.setMinHeight(TITLE_BAR);
        bar.setPrefHeight(TITLE_BAR);
        bar.getStyleClass().add("track-bar");
        io.github.luanfrombrazil.secondbrain.ui.WindowFrame.makeDraggable(bar);
        return bar;
    }

    /** The height of the bar that is also the window's title bar, as in IntelliJ's New UI. */
    static final double TITLE_BAR = 40;

    /**
     * Minimize, maximize (restore while maximized) and close, in the Windows order and look:
     * 46 px wide, the whole height of the bar, 10 px glyphs; close turns red under the mouse.
     */
    static HBox windowButtons() {
        Button minimize = windowButton("minimize", "Minimizar");
        minimize.setOnAction(e -> {
            if (minimize.getScene().getWindow() instanceof Stage stage) {
                stage.setIconified(true);
            }
        });
        Button maximize = windowButton("maximize", "Maximizar");
        maximize.setOnAction(e -> {
            if (maximize.getScene().getWindow() instanceof Stage stage) {
                io.github.luanfrombrazil.secondbrain.ui.WindowFrame.toggleMaximize(stage);
            }
        });
        // The same state whichever way the window was maximized: button, double click, drag to the top.
        io.github.luanfrombrazil.secondbrain.ui.WindowFrame.onMaximizedChanged(maximize, maximized -> {
            String tip = maximized ? "Restaurar" : "Maximizar";
            maximize.setGraphic(io.github.luanfrombrazil.secondbrain.ui.Icons.windowGlyph(maximized ? "restore" : "maximize"));
            maximize.getTooltip().setText(tip);
            maximize.setAccessibleText(tip);
        });
        Button close = windowButton("close", "Fechar");
        close.getStyleClass().add("window-close");
        close.setOnAction(e -> javafx.application.Platform.exit());
        HBox buttons = new HBox(0, minimize, maximize, close);
        buttons.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        buttons.setMinHeight(TITLE_BAR);
        buttons.setPrefHeight(TITLE_BAR);
        HBox.setMargin(buttons, new Insets(0, 0, 0, 28));
        return buttons;
    }

    private static Button windowButton(String glyph, String tip) {
        Button button = new Button();
        button.setGraphic(io.github.luanfrombrazil.secondbrain.ui.Icons.windowGlyph(glyph));
        button.getStyleClass().add("window-button");
        button.setTooltip(new javafx.scene.control.Tooltip(tip));
        button.setAccessibleText(tip);
        button.setFocusTraversable(false);
        button.setMaxHeight(Double.MAX_VALUE);
        return button;
    }

    private void editPreamble() {
        if (editor == null) {
            status.setText("Crie uma trilha antes de editar o preâmbulo.");
            return;
        }
        Track track = editor.track();
        TextArea text = new TextArea(track.preamble());
        Button save = new Button("Salvar");
        Label hint = new Label("Vale para todas as notas da trilha, ao abrir cada uma.");
        hint.getStyleClass().add("label-text");
        Stage stage = new Stage();
        save.setOnAction(e -> attempt(() -> {
            track.setPreamble(text.getText());
            vault.saveTrack(track);
            stage.close();
        }));
        VBox box = new VBox(8, text, hint, save);
        box.setPadding(new Insets(10));
        VBox.setVgrow(text, Priority.ALWAYS);
        Scene scene = new Scene(box, 620, 420);
        scene.getStylesheets().addAll(getScene().getStylesheets());
        stage.initOwner(getScene().getWindow());
        stage.setTitle("Preâmbulo · " + track.name());
        stage.setScene(scene);
        stage.show();
    }

    private javafx.scene.Node explorerPanel() {
        explorer.setShowRoot(false);
        explorer.setCellFactory(tree -> {
            TreeCell<Entry> cell = new TreeCell<>() {
                @Override
                protected void updateItem(Entry entry, boolean empty) {
                    super.updateItem(entry, empty);
                    setText(null);
                    if (empty || entry == null) {
                        setGraphic(null);
                        return;
                    }
                    // The row fits the panel, so a long name shortens instead of pushing the + away.
                    HBox row = (HBox) explorerRow(entry);
                    int depth = explorer.getTreeItemLevel(getTreeItem());
                    row.setMinWidth(0);
                    row.prefWidthProperty().bind(explorer.widthProperty().subtract(28 + 18 * depth));
                    row.maxWidthProperty().bind(row.prefWidthProperty());
                    setGraphic(row);
                }
            };
            dragBetweenTracks(cell);
            return cell;
        });
        // Writing is the center of the app: a double click on a card opens the card and its note together.
        // Read from the selection, not from the cell, because the tree may be rebuilt between the clicks.
        explorer.setOnMouseClicked(e -> {
            TreeItem<Entry> item = explorer.getSelectionModel().getSelectedItem();
            if (e.getClickCount() == 2 && item != null && item.getValue() != null && item.getValue().card() != null) {
                Entry entry = item.getValue();
                reveal(entry);
                closeNoteEditor();
                openCard(entry.card().id());
                openNoteEditor(entry.card());
            }
        });
        explorer.getSelectionModel().selectedItemProperty().addListener((o, a, item) -> {
            if (item != null && item.getValue() != null && !syncingSelection) {
                reveal(item.getValue());
            }
        });
        // Ctrl and a click pick several rows; the graph shows the same cards selected.
        explorer.getSelectionModel().setSelectionMode(javafx.scene.control.SelectionMode.MULTIPLE);
        explorer.getSelectionModel().getSelectedItems().addListener(
                (javafx.collections.ListChangeListener<TreeItem<Entry>>) change -> {
                    if (syncingSelection || editor == null) {
                        return;
                    }
                    List<String> ids = new ArrayList<>();
                    for (TreeItem<Entry> item : List.copyOf(explorer.getSelectionModel().getSelectedItems())) {
                        if (item != null && item.getValue() != null && item.getValue().card() != null
                                && cardIn(item.getValue().card().id()) != null) {
                            ids.add(item.getValue().card().id());
                        }
                    }
                    if (ids.size() > 1) {
                        // After the row's own reveal, which focuses only the last card.
                        javafx.application.Platform.runLater(() -> graphView.setSelection(ids));
                    }
                });
        VBox.setVgrow(explorer, Priority.ALWAYS);

        Button add = iconButton("plus", "Nova trilha");
        add.setOnAction(e -> createTrack());
        Button collapse = iconButton("panel", "Recolher o explorador");
        collapse.setOnAction(e -> setExplorerCollapsed(true));
        Pane space = new Pane();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox header = new HBox(4, space, add, collapse);
        header.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);

        searchField.setPromptText("Buscar");
        searchField.getStyleClass().add("search-field");
        searchField.textProperty().addListener((o, before, now) -> rebuildExplorer());
        Label shortcut = new Label("Ctrl F");
        shortcut.getStyleClass().add("shortcut-hint");
        javafx.scene.Node searchIcon = io.github.luanfrombrazil.secondbrain.ui.Icons.icon("search", 14);
        StackPane search = new StackPane(searchField, searchIcon, shortcut);
        StackPane.setAlignment(searchIcon, javafx.geometry.Pos.CENTER_LEFT);
        StackPane.setMargin(searchIcon, new Insets(0, 0, 0, 10));
        StackPane.setAlignment(shortcut, javafx.geometry.Pos.CENTER_RIGHT);
        StackPane.setMargin(shortcut, new Insets(0, 10, 0, 0));
        shortcut.setMouseTransparent(true);

        // The + of the header already creates tracks, so there is no big button at the bottom.
        VBox panel = new VBox(8, header, search, explorer);
        panel.setPadding(new Insets(8, 12, 12, 12));
        panel.setPrefWidth(280);
        panel.setMinWidth(280);
        panel.getStyleClass().add("explorer");

        Button expand = iconButton("panel", "Abrir o explorador");
        expand.setOnAction(e -> setExplorerCollapsed(false));
        Button addCollapsed = iconButton("plus", "Nova trilha");
        addCollapsed.setOnAction(e -> createTrack());
        Button searchCollapsed = iconButton("search", "Buscar");
        searchCollapsed.setOnAction(e -> {
            setExplorerCollapsed(false);
            searchField.requestFocus();
        });
        collapsedExplorer.getChildren().setAll(expand, addCollapsed, searchCollapsed);
        collapsedExplorer.setAlignment(javafx.geometry.Pos.TOP_CENTER);
        collapsedExplorer.setPadding(new Insets(8, 0, 8, 0));
        collapsedExplorer.setPrefWidth(48);
        collapsedExplorer.setMinWidth(48);
        collapsedExplorer.getStyleClass().add("explorer");
        expandedExplorer = panel;
        return panel;
    }

    private final TextField searchField = new TextField();
    private final VBox collapsedExplorer = new VBox(6);
    private javafx.scene.Node expandedExplorer;
    private boolean showsConnections = true;
    private boolean showsLinks = true;

    private static final String MOVE_DRAG = "secondbrain-move:";

    /** A card dragged in the explorer onto a row of another track moves to the root of that track. */
    private void dragBetweenTracks(TreeCell<Entry> cell) {
        cell.setOnDragDetected(e -> {
            Entry entry = cell.getItem();
            if (entry == null || entry.card() == null) {
                return;
            }
            javafx.scene.input.Dragboard board = cell.startDragAndDrop(javafx.scene.input.TransferMode.MOVE);
            javafx.scene.input.ClipboardContent content = new javafx.scene.input.ClipboardContent();
            content.putString(MOVE_DRAG + entry.card().id());
            board.setContent(content);
            e.consume();
        });
        cell.setOnDragOver(e -> {
            Track target = cell.getItem() == null ? null : cell.getItem().track();
            String id = draggedCard(e.getDragboard());
            if (target != null && id != null && locate(id).map(found -> found.track() != target).orElse(false)) {
                e.acceptTransferModes(javafx.scene.input.TransferMode.MOVE);
            }
            e.consume();
        });
        cell.setOnDragEntered(e -> {
            if (cell.getItem() != null && draggedCard(e.getDragboard()) != null) {
                cell.getStyleClass().add("drop-target");
            }
        });
        cell.setOnDragExited(e -> cell.getStyleClass().remove("drop-target"));
        cell.setOnDragDropped(e -> {
            String id = draggedCard(e.getDragboard());
            boolean moved = id != null && cell.getItem() != null && moveCardToTrack(id, cell.getItem().track());
            e.setDropCompleted(moved);
            e.consume();
        });
    }

    private static String draggedCard(javafx.scene.input.Dragboard board) {
        return board.hasString() && board.getString().startsWith(MOVE_DRAG)
                ? board.getString().substring(MOVE_DRAG.length()) : null;
    }

    /** Moves the card to the root of the track; Ctrl Z in the card's old track puts it back. */
    boolean moveCardToTrack(String cardId, Track target) {
        java.util.Optional<Located> found = locate(cardId);
        if (found.isEmpty() || found.get().track() == target) {
            return false;
        }
        boolean[] moved = {false};
        attempt(() -> {
            Located from = found.get();
            if (cardEditor != null && cardEditor.card() == from.card()) {
                closeNoteEditor();
                closeCardEditor();
            }
            moved[0] = editorFor(from.track()).moveToTrack(from.parent(), from.card(), target);
            if (moved[0]) {
                afterEdit();
                status.setText("“" + from.card().title() + "” foi para " + target.name()
                        + ". Ctrl Z em " + from.track().name() + " desfaz.");
            } else {
                status.setText("Ainda não dá para mover um card com grafo interno.");
            }
        });
        return moved[0];
    }

    /** The expand button of a row: the graph shows that card expanded, up close. */
    void expandInGraph(Entry entry) {
        showKanban(false);
        reveal(entry);
        graphView.showExpanded(entry.card().id());
    }

    private static boolean isInside(javafx.scene.Node node, javafx.scene.Node container) {
        for (javafx.scene.Node n = node; n != null; n = n.getParent()) {
            if (n == container) {
                return true;
            }
        }
        return false;
    }

    /** A card just created: selected in the graph, with its title ready to be typed. */
    private void showNewCard(Card card) {
        graphView.focusCard(card.id());
        openCard(card.id());
        if (cardEditor != null) {
            cardEditor.focusTitle();
        }
    }

    /** The + of a track in the explorer: a card at the root of that track, opened in the editor. */
    void createCardInTrack(Track track) {
        attempt(() -> {
            if (editor == null || editor.track() != track) {
                openTrack(track);
            }
            if (editor.parent() != null) {
                editor.open(null);
                showLevel(true);
            }
            Card card = editor.createCard("Novo card", null);
            afterEdit();
            showNewCard(card);
        });
    }

    /** The explorer turns into a bar of icons; only the room on screen changes. */
    private void setExplorerCollapsed(boolean collapsed) {
        setLeft(collapsed ? collapsedExplorer : expandedExplorer);
    }

    /** One row of the explorer: the icon of what it is, the name and, for a track, how many cards it has. */
    private javafx.scene.Node explorerRow(Entry entry) {
        Label name = new Label(entry.label());
        name.setMinWidth(0);
        name.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(name, Priority.ALWAYS);
        HBox row = new HBox(8);
        row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        if (entry.card() == null) {
            name.getStyleClass().add("explorer-track");
            Label count = new Label(String.valueOf(countCards(entry.track().cards())));
            count.getStyleClass().add("explorer-count");
            // The name gives way first: the count and the + always show whole.
            count.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            Button add = iconButton("plus", "Novo card em " + entry.track().name());
            add.getStyleClass().add("explorer-add");
            add.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            add.setOnAction(e -> createCardInTrack(entry.track()));
            row.getChildren().addAll(io.github.luanfrombrazil.secondbrain.ui.Icons.icon("layers", 14), name, count, add);
        } else {
            // Shown under the mouse: opens this card expanded in the graph, up close.
            Button expand = iconButton("chevron-down", "Expandir no grafo");
            expand.getStyleClass().add("row-expand");
            expand.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            expand.setOnAction(e -> expandInGraph(entry));
            Button inner = iconButton("maximize", "Abrir o grafo interno");
            inner.getStyleClass().add("row-expand");
            inner.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
            inner.setOnAction(e -> {
                showKanban(false);
                reveal(entry);
                openInnerGraph(entry.card().id());
            });
            row.getChildren().addAll(io.github.luanfrombrazil.secondbrain.ui.Icons.icon("square", 14,
                    TrackGraphBridge.color(entry.track(), entry.card())), name, expand, inner);
        }
        return row;
    }

    private static int countCards(List<Card> cards) {
        int count = 0;
        for (Card card : cards) {
            count += 1 + countCards(card.innerCards());
        }
        return count;
    }

    private void createTrack() {
        javafx.scene.control.TextInputDialog dialog = new javafx.scene.control.TextInputDialog();
        dialog.setTitle("Nova trilha");
        dialog.setHeaderText(null);
        dialog.setContentText("Nome da trilha:");
        if (getScene() != null) {
            dialog.initOwner(getScene().getWindow());
            dialog.getDialogPane().getStylesheets().addAll(getScene().getStylesheets());
        }
        dialog.showAndWait().map(String::strip).filter(name -> !name.isEmpty()).ifPresent(name -> attempt(() -> {
            Track track = vault.createTrack(name);
            rebuildExplorer();
            openTrack(track);
        }));
    }

    private void openTrack(Track track) throws IOException {
        closeNoteEditor();
        closeCardEditor();
        editor = editors.containsKey(track) ? editors.get(track) : new LevelEditor(vault, track);
        editors.put(track, editor);
        editor.open(null);
        showLevel(true);
    }

    private void reveal(Entry entry) {
        attempt(() -> {
            if (editor == null || editor.track() != entry.track()) {
                openTrack(entry.track());
            }
            if (entry.card() == null) {
                editor.open(null);
                showLevel(false);
                return;
            }
            if (editor.parent() != entry.parent()) {
                editor.open(entry.parent());
                showLevel(true);
            }
            graphView.focusCard(entry.card().id());
        });
    }

    /** @param fresh true when the level changed, so the camera frames it */
    private void showLevel(boolean fresh) {
        TrackGraphBridge.View data = TrackGraphBridge.build(editor.track(), editor.level(), this::readNote, placedFiles());
        if (fresh) {
            graphView.show(data.graph(), data.cards(), fileNotes());
        } else {
            graphView.refresh(data.graph(), data.cards(), fileNotes());
        }
        graphView.setGhosts(ghosts());
        fillKanbanTools();
        showBoard();
        if (calendarTab.isSelected()) {
            calendarView.refresh();
        }
        rebuildPath();
        // Later, and only if needed: this may run while the explorer is changing its selection.
        javafx.application.Platform.runLater(this::rebuildExplorerIfLevelChanged);
    }

    /** The explorer only changes with the level when inner notes are hidden. */
    private void rebuildExplorerIfLevelChanged() {
        Card shown = editor == null ? null : editor.parent();
        if (shown != explorerLevel) {
            rebuildExplorer();
        }
    }

    private void rebuildPath() {
        path.getChildren().clear();
        path.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Button root = new Button(editor.track().name(), io.github.luanfrombrazil.secondbrain.ui.Icons.icon("layers", 16));
        root.getStyleClass().add("track-name");
        root.setOnAction(e -> {
            editor.open(null);
            showLevel(true);
        });
        path.getChildren().add(root);
        if (editor.parent() != null) {
            Label inner = new Label("›  " + editor.parent().title());
            inner.getStyleClass().add("label-text");
            path.getChildren().add(inner);
        }
    }

    private javafx.scene.Node explorerOption() {
        CheckBox option = new CheckBox("Mostrar no explorador");
        option.setSelected(showInnerCards);
        option.setOnAction(e -> {
            showInnerCards = option.isSelected();
            rebuildExplorer();
            saveSettings();
        });
        ComboBox<FileDrop> drop = new ComboBox<>();
        drop.getItems().addAll(FileDrop.values());
        drop.setValue(fileDrop);
        drop.setOnAction(e -> {
            fileDrop = drop.getValue();
            saveSettings();
        });
        Label dropLabel = new Label("Ao adicionar arquivos");
        dropLabel.getStyleClass().add("label-text");
        return new VBox(6, option, dropLabel, drop);
    }

    /**
     * A card's inner notes are listed only when the user asks for it in the settings, or while
     * that card's inner graph is open, so a card does not look like a mere folder.
     */
    private void rebuildExplorer() {
        explorerLevel = editor == null ? null : editor.parent();
        openPath.clear();
        if (editor != null && editor.parent() != null) {
            collectPath(editor.track().cards(), editor.parent());
        }
        TreeItem<Entry> root = new TreeItem<>();
        String search = searchField.getText() == null ? "" : searchField.getText().strip().toLowerCase(java.util.Locale.ROOT);
        for (Track track : vault.tracks()) {
            TreeItem<Entry> item = new TreeItem<>(new Entry(track, null, null));
            item.setExpanded(true);
            addCards(item, track, null, track.cards(), search);
            if (search.isEmpty() || !item.getChildren().isEmpty()) {
                root.getChildren().add(item);
            }
        }
        explorer.setRoot(root);
    }

    /** While searching, every card whose title matches shows, with the cards above it, at any depth. */
    private void addCards(TreeItem<Entry> into, Track track, Card parent, List<Card> cards, String search) {
        for (Card card : new ArrayList<>(cards)) {
            TreeItem<Entry> item = new TreeItem<>(new Entry(track, card, parent));
            item.setExpanded(true);
            if (!search.isEmpty() || showInnerCards || openPath.contains(card)) {
                addCards(item, track, card, card.innerCards(), search);
            }
            if (search.isEmpty() || !item.getChildren().isEmpty()
                    || card.title().toLowerCase(java.util.Locale.ROOT).contains(search)) {
                into.getChildren().add(item);
            }
        }
    }

    private boolean collectPath(List<Card> level, Card target) {
        for (Card card : level) {
            if (card == target || collectPath(card.innerCards(), target)) {
                openPath.add(card);
                return true;
            }
        }
        return false;
    }

    @Override
    public void createCardAt(double worldX, double worldY, double screenX, double screenY) {
        if (editor == null) {
            status.setText("Crie uma trilha antes de criar cards.");
            return;
        }
        TextField title = new TextField();
        title.setPromptText("Título do card");
        title.setPrefWidth(220);
        title.relocate(screenX, screenY);
        overlay.getChildren().setAll(title);
        title.setOnAction(e -> {
            String text = title.getText().strip();
            overlay.getChildren().clear();
            if (!text.isEmpty()) {
                attempt(() -> {
                    Card created = editor.createCard(text, new double[]{worldX, worldY});
                    javafx.application.Platform.runLater(() -> graphView.focusCard(created.id()));
                    afterEdit();
                });
            }
        });
        title.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                overlay.getChildren().clear();
            }
        });
        title.focusedProperty().addListener((o, was, focused) -> {
            if (!focused) {
                overlay.getChildren().clear();
            }
        });
        title.requestFocus();
    }

    @Override
    /** Between two cards, a dependency; with a file on either side, only a link. */
    public void connect(String sourceId, String targetId) {
        attempt(() -> {
            Card source = cardIn(sourceId);
            Card target = cardIn(targetId);
            if (source != null && target != null) {
                if (editor.connect(sourceId, targetId)) {
                    afterEdit();
                }
            } else if (source != null || target != null) {
                editor.link(source != null ? source : target, source != null ? targetId : sourceId);
                afterEdit();
            }
        });
    }

    private Card cardIn(String id) {
        return editor.level().stream().filter(c -> c.id().equals(id)).findFirst().orElse(null);
    }

    private List<TrackGraphBridge.PlacedFile> placedFiles() {
        return vault.placedFiles(editor.track(), editor.parent()).stream()
                .map(f -> new TrackGraphBridge.PlacedFile(f.id(), f.name(), f.point(),
                        java.nio.file.Files.exists(vault.location(f))))
                .toList();
    }

    /** One click: the note peeks at the right of the graph, unless an editor is open there. */
    @Override
    public void cardSelected(String id) {
        if (cardEditor != null || noteEditor != null) {
            return;
        }
        Card card = id == null ? null
                : editor.level().stream().filter(c -> c.id().equals(id)).findFirst().orElse(null);
        if (card == null || !Files.exists(vault.pdfPath(card))) {
            setRight(null);
            return;
        }
        setRight(new NotePaper(vault.pdfPath(card), () -> openNoteEditor(card)));
    }

    /** A checkbox on the card: the same edit as in the card editor, so it can be undone and the state follows. */
    @Override
    public void taskToggled(String cardId, int index) {
        levelCard(cardId).ifPresent(card -> card.property(io.github.luanfrombrazil.secondbrain.property.TasksProperty.class)
                .filter(tasks -> index < tasks.tasks().size())
                .ifPresent(tasks -> attempt(() -> {
                    editor.setTaskDone(card, index, !tasks.tasks().get(index).done());
                    afterEdit();
                })));
    }

    /** A card dragged to another snap column in the dependency layout (D-83). */
    @Override
    public void columnChosen(String cardId, int column) {
        levelCard(cardId).ifPresent(card -> attempt(() -> {
            editor.setColumn(card, column);
            afterEdit();
        }));
    }

    /** The maximize button on the card. */
    @Override
    public void openInnerGraph(String cardId) {
        levelCard(cardId).ifPresent(card -> {
            closeNoteEditor();
            closeCardEditor();
            editor.open(card);
            showLevel(true);
        });
    }

    private java.util.Optional<Card> levelCard(String id) {
        return editor.level().stream().filter(c -> c.id().equals(id)).findFirst();
    }

    // The calendar: the dates of every track, edited through the editor of the card's own track.

    /** Where a card of any track lives. */
    private record Located(Track track, Card card, Card parent) {
    }

    private java.util.Optional<Located> locate(String cardId) {
        for (Track track : vault.tracks()) {
            Located found = locate(track, null, track.cards(), cardId);
            if (found != null) {
                return java.util.Optional.of(found);
            }
        }
        return java.util.Optional.empty();
    }

    private static Located locate(Track track, Card parent, List<Card> cards, String cardId) {
        for (Card card : cards) {
            if (card.id().equals(cardId)) {
                return new Located(track, card, parent);
            }
            Located inner = locate(track, card, card.innerCards(), cardId);
            if (inner != null) {
                return inner;
            }
        }
        return null;
    }

    private LevelEditor editorFor(Track track) throws IOException {
        LevelEditor found = editors.get(track);
        if (found == null) {
            found = new LevelEditor(vault, track);
            editors.put(track, found);
        }
        return found;
    }

    private java.util.Optional<io.github.luanfrombrazil.secondbrain.property.DateProperty> dateOf(Card card, String uid) {
        return card.properties().stream()
                .filter(p -> p instanceof io.github.luanfrombrazil.secondbrain.property.DateProperty d && d.uid().equals(uid))
                .map(p -> (io.github.luanfrombrazil.secondbrain.property.DateProperty) p).findFirst();
    }

    @Override
    public List<CalendarEntry> entries(java.time.LocalDate from, java.time.LocalDate to) {
        return CalendarBridge.entries(vault.tracks(), hiddenCalendars, from, to);
    }

    @Override
    public List<CalendarSource.TrackCalendar> tracks() {
        return CalendarBridge.tracks(vault.tracks(), hiddenCalendars);
    }

    @Override
    public List<CalendarSource.Undated> undated() {
        return editor == null ? List.of() : CalendarBridge.undated(editor.track(), editor.level());
    }

    @Override
    public void trackShown(String trackId, boolean shown) {
        if (shown) {
            hiddenCalendars.remove(trackId);
        } else {
            hiddenCalendars.add(trackId);
        }
        saveSettings();
        calendarView.refresh();
    }

    /** Moves the whole date, or the whole series of a repeating one, by the days dragged. */
    @Override
    public void moveDate(String cardId, String dateUid, java.time.LocalDate from, java.time.LocalDate to) {
        locate(cardId).ifPresent(found -> dateOf(found.card(), dateUid).ifPresent(date -> attempt(() -> {
            long days = java.time.temporal.ChronoUnit.DAYS.between(from, to);
            editorFor(found.track()).updateDate(found.card(), date.movedTo(date.day().plusDays(days)));
            afterEdit();
        })));
    }

    @Override
    public void setDateTime(String cardId, String dateUid, java.time.LocalTime time) {
        locate(cardId).ifPresent(found -> dateOf(found.card(), dateUid)
                .filter(date -> !java.util.Objects.equals(date.time(), time))
                .ifPresent(date -> attempt(() -> {
                    editorFor(found.track()).updateDate(found.card(), date.withTime(time));
                    afterEdit();
                })));
    }

    @Override
    public void addDate(String cardId, java.time.LocalDate day, java.time.LocalTime time) {
        Card card = cardIn(cardId);
        if (card == null) {
            return;
        }
        attempt(() -> {
            editor.addDate(card, time == null
                    ? io.github.luanfrombrazil.secondbrain.property.DateProperty.onDay("Data", day)
                    : io.github.luanfrombrazil.secondbrain.property.DateProperty.at("Data", day, time));
            afterEdit();
        });
    }

    /** A double click on the calendar: the card goes to the open level, with a date on that day. */
    @Override
    public void createCard(String title, java.time.LocalDate day, java.time.LocalTime time) {
        if (editor == null) {
            status.setText("Crie uma trilha antes de criar cards.");
            return;
        }
        attempt(() -> {
            Card card = editor.createCard(title, null);
            editor.addDate(card, time == null
                    ? io.github.luanfrombrazil.secondbrain.property.DateProperty.onDay("", day)
                    : io.github.luanfrombrazil.secondbrain.property.DateProperty.at("", day, time));
            afterEdit();
        });
    }

    /** Double click: opens the card's editor; a card of another level or track is opened where it lives. */
    @Override
    public void openCard(String id) {
        if (vault.elements().containsKey(id)) {
            elementClicked(id);
            return;
        }
        if (cardIn(id) == null) {
            java.util.Optional<Located> found = locate(id);
            if (found.isEmpty()) {
                return;
            }
            attempt(() -> {
                if (editor == null || editor.track() != found.get().track()) {
                    openTrack(found.get().track());
                }
                if (editor.parent() != found.get().parent()) {
                    editor.open(found.get().parent());
                    showLevel(true);
                }
            });
        }
        editor.level().stream().filter(c -> c.id().equals(id)).findFirst().ifPresent(card -> {
            cardEditor = new CardEditorPane(editor, card, new CardEditorPane.Host() {
                @Override
                public void edited() {
                    afterEdit();
                }

                @Override
                public void showError(IOException error) {
                    status.setText("Erro: " + error.getMessage());
                }

                @Override
                public void close() {
                    closeCardEditor();
                }

                @Override
                public void openNote(Card card) {
                    openNoteEditor(card);
                }

                @Override
                public void openInnerGraph(Card card) {
                    MainView.this.openInnerGraph(card.id());
                }

                @Override
                public void delete(Card card) {
                    attempt(() -> {
                        if (editor.deleteCard(card.id())) {
                            closeNoteEditor();
                            closeCardEditor();
                            afterEdit();
                            status.setText("Card excluído. Ctrl Z desfaz.");
                        } else {
                            status.setText("Ainda não dá para excluir um card com grafo interno.");
                        }
                    });
                }
            });
            setRight(cardEditor);
        });
    }

    private void openNoteEditor(Card card) {
        attempt(() -> {
            closeNoteEditor();
            vault.fillIfEmpty(editor.track(), card);
            noteEditor = new NoteEditorPane(() -> vault.notePath(card), vault.cacheFolder(card),
                    editor.track()::preamble, card::title, () -> linkTargets(card), this::closeNoteEditor);
            // As in the screens: while writing, the graph gives way to the editor and the preview.
            noteArea.setCenter(noteEditor);
            noteArea.setLeft(cardEditor);
            setRight(null);
            setCenter(noteArea);
        });
    }

    /** Up to four headings per note that are not cards yet and were not refused (D-57). */
    private Map<String, List<String>> ghosts() {
        Map<String, List<String>> ghosts = new HashMap<>();
        for (Card card : editor.level()) {
            String text = readNote(card);
            if (text == null) {
                continue;
            }
            java.util.Set<String> taken = new java.util.HashSet<>(card.refusedSections());
            card.innerCards().forEach(inner -> taken.add(inner.title()));
            List<String> titles = NoteSections.titles(NoteDocument.source(text)).stream()
                    .filter(title -> !taken.contains(title))
                    .distinct()
                    .limit(MAX_GHOSTS)
                    .toList();
            if (!titles.isEmpty()) {
                ghosts.put(card.id(), titles);
            }
        }
        return ghosts;
    }

    /** The files linked to each card of the level, shown up close; a missing one is marked. */
    private List<io.github.luanfrombrazil.secondbrain.graph.view.data.PointNote> fileNotes() {
        List<io.github.luanfrombrazil.secondbrain.graph.view.data.PointNote> notes = new ArrayList<>();
        for (Card card : editor.level()) {
            for (String link : card.links()) {
                var element = vault.elements().get(link);
                if (element != null && !element.placed()) {
                    String name = java.nio.file.Files.exists(vault.location(element)) ? element.name() : "\u26a0 " + element.name();
                    notes.add(new io.github.luanfrombrazil.secondbrain.graph.view.data.PointNote(
                            name, List.of(card.id()), element.id()));
                }
            }
        }
        return notes;
    }

    @Override
    public void elementClicked(String elementId) {
        var element = vault.elements().get(elementId);
        if (element == null) {
            return;
        }
        java.nio.file.Path file = vault.location(element);
        if (!java.nio.file.Files.exists(file)) {
            status.setText("Arquivo não encontrado: " + file);
            return;
        }
        if (file.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")
                && cardEditor == null && noteEditor == null) {
            // A PDF opens in the same paper as a note, beside the graph.
            setRight(new NotePaper(file, "Abrir fora", () -> openOutside(file), true));
            return;
        }
        openOutside(file);
    }

    private void openOutside(java.nio.file.Path file) {
        Thread.ofVirtual().start(() -> {
            try {
                java.awt.Desktop.getDesktop().open(file.toFile());
            } catch (IOException | RuntimeException e) {
                javafx.application.Platform.runLater(() -> status.setText("Não foi possível abrir: " + e.getMessage()));
            }
        });
    }

    @Override
    public void filesDropped(String cardId, List<java.nio.file.Path> files, double worldX, double worldY) {
        Card card = cardId == null ? null
                : editor.level().stream().filter(c -> c.id().equals(cardId)).findFirst().orElse(null);
        FileDrop choice = fileDrop == FileDrop.ASK ? askFileDrop() : fileDrop;
        if (choice == null) {
            return;
        }
        attempt(() -> {
            List<java.nio.file.Path> contents = filesInside(files);
            if (contents.isEmpty()) {
                status.setText("Nenhum arquivo para adicionar.");
                return;
            }
            if (card == null) {
                editor.placeFiles(contents, choice == FileDrop.MOVE, worldX, worldY);
            } else {
                editor.addFiles(card, contents, choice == FileDrop.MOVE);
            }
            afterEdit();
        });
    }

    /** A dropped folder adds the files inside it, at any depth, and not the folder itself. */
    private static List<java.nio.file.Path> filesInside(List<java.nio.file.Path> dropped) throws IOException {
        List<java.nio.file.Path> files = new ArrayList<>();
        for (java.nio.file.Path path : dropped) {
            if (java.nio.file.Files.isDirectory(path)) {
                try (var walk = java.nio.file.Files.walk(path)) {
                    walk.filter(java.nio.file.Files::isRegularFile).sorted().forEach(files::add);
                }
            } else if (java.nio.file.Files.isRegularFile(path)) {
                files.add(path);
            }
        }
        return files;
    }

    /** Asks once; with "do not ask again", the answer becomes the setting. */
    private FileDrop askFileDrop() {
        ButtonType move = new ButtonType("Mover para a pasta do card");
        ButtonType path = new ButtonType("Guardar só o caminho");
        CheckBox remember = new CheckBox("Não perguntar mais");
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "", move, path, ButtonType.CANCEL);
        alert.setHeaderText("Adicionar arquivo ao card");
        alert.getDialogPane().setContent(new VBox(10,
                new Label("Mover o arquivo para dentro do acervo, ou deixar onde está e guardar só o caminho?"),
                remember));
        alert.initOwner(getScene().getWindow());
        ButtonType answer = alert.showAndWait().orElse(ButtonType.CANCEL);
        FileDrop choice = answer == move ? FileDrop.MOVE : answer == path ? FileDrop.PATH_ONLY : null;
        if (choice != null && remember.isSelected()) {
            fileDrop = choice;
            saveSettings();
        }
        return choice;
    }

    @Override
    public void ghostClicked(String cardId, String title, double screenX, double screenY) {
        Card card = editor.level().stream().filter(c -> c.id().equals(cardId)).findFirst().orElse(null);
        if (card == null) {
            return;
        }
        javafx.scene.control.MenuItem create = new javafx.scene.control.MenuItem("Criar card \u201c" + title + "\u201d");
        create.setOnAction(e -> attempt(() -> {
            editor.createInnerCard(card, title);
            afterEdit();
        }));
        javafx.scene.control.MenuItem refuse = new javafx.scene.control.MenuItem("Recusar sugestão");
        refuse.setOnAction(e -> attempt(() -> {
            editor.refuseSection(card, title);
            afterEdit();
        }));
        new javafx.scene.control.ContextMenu(create, refuse).show(graphView, screenX, screenY);
    }

    private String readNote(Card card) {
        try {
            return java.nio.file.Files.readString(vault.notePath(card));
        } catch (java.nio.file.NoSuchFileException e) {
            return null;
        } catch (IOException e) {
            return "";
        }
    }

    /** The other cards of the open level, named by file name, or by path when the name repeats. */
    private List<NoteLinks.Target> linkTargets(Card current) {
        Map<String, Long> repeated = new HashMap<>();
        editor.level().forEach(c -> repeated.merge(fileName(c), 1L, Long::sum));
        return editor.level().stream()
                .filter(c -> c != current)
                .map(c -> new NoteLinks.Target(
                        repeated.get(fileName(c)) > 1 ? c.notePath().replaceFirst("\\.tex$", "") : fileName(c),
                        c.title()))
                .toList();
    }

    private static String fileName(Card card) {
        String path = card.notePath().replaceFirst("\\.tex$", "");
        return path.substring(path.lastIndexOf('/') + 1);
    }

    /** Files changed outside the app, in a burst: redraw the graph and check the open note. */
    private void applyExternalChanges() {
        boolean openNoteChanged = noteEditor != null
                && externalChanges.contains(noteEditor.texFile().toAbsolutePath());
        externalChanges.clear();
        if (editor != null && noteEditor == null) {
            showLevel(false);
        }
        if (openNoteChanged) {
            noteEditor.externalChange();
        }
    }

    /** Stops watching the folder. */
    void close() throws IOException {
        watcher.close();
        closeNoteEditor();
    }

    private void closeNoteEditor() {
        if (noteEditor != null) {
            noteEditor.saveNow();
            noteEditor = null;
            noteArea.setCenter(null);
            noteArea.setLeft(null);
            setCenter(viewArea());
            showLevel(false);
            setRight(cardEditor);
        }
    }

    private void closeCardEditor() {
        cardEditor = null;
        noteArea.setLeft(null);
        setRight(null);
    }

    private void afterEdit() {
        status.setText("");
        showLevel(false);
        rebuildExplorer();
        if (cardEditor != null) {
            if (editor.level().contains(cardEditor.card())) {
                cardEditor.refresh();
            } else {
                closeCardEditor();
            }
        }
    }

    private void onKey(KeyEvent event) {
        if (FIND.match(event)) {
            // Ctrl F: in the note, find in its text; anywhere else, search the cards in the explorer.
            if (noteEditor != null && getCenter() == noteArea) {
                noteEditor.showFind();
            } else {
                setExplorerCollapsed(false);
                searchField.requestFocus();
                searchField.selectAll();
            }
            event.consume();
            return;
        }
        if (event.getTarget() instanceof TextField || editor == null) {
            return;
        }
        if (UNDO.match(event)) {
            attempt(() -> {
                if (editor.undo()) {
                    afterEdit();
                }
            });
            event.consume();
        } else if (REDO.match(event)) {
            attempt(() -> {
                if (editor.redo()) {
                    afterEdit();
                }
            });
            event.consume();
        } else if (event.getCode() == KeyCode.DELETE && !selectedCards().isEmpty()) {
            deleteSelected(selectedCards());
            event.consume();
        }
    }

    /** Deletes every selected card and file; each one can be undone with Ctrl Z. */
    void deleteSelected(List<String> ids) {
        attempt(() -> {
            int kept = 0;
            for (String id : ids) {
                if (cardIn(id) == null && !vault.elements().containsKey(id)) {
                    continue;
                }
                if (vault.elements().containsKey(id)) {
                    editor.forgetFile(id);
                } else if (!editor.deleteCard(id)) {
                    kept++;
                }
            }
            closeCardEditorIfGone();
            afterEdit();
            graphView.setSelection(List.of());
            if (kept > 0) {
                status.setText(kept == 1 ? "Um card com grafo interno não foi excluído."
                        : kept + " cards com grafo interno não foram excluídos.");
            } else if (ids.size() > 1) {
                status.setText(ids.size() + " itens excluídos. Ctrl Z desfaz um por vez.");
            }
        });
    }

    private void closeCardEditorIfGone() {
        if (cardEditor != null && !editor.level().contains(cardEditor.card())) {
            closeNoteEditor();
            closeCardEditor();
        }
    }

    /** The cards selected in the view that is showing: several in the graph with Ctrl. */
    private List<String> selectedCards() {
        if (kanbanTab.isSelected()) {
            return kanbanView.selectedCard() == null ? List.of() : List.of(kanbanView.selectedCard());
        }
        return List.copyOf(graphView.selection());
    }

    /** Ctrl and a click in the graph: the explorer selects the same cards. */
    @Override
    public void selectionChanged(java.util.Set<String> ids) {
        syncingSelection = true;
        try {
            explorer.getSelectionModel().clearSelection();
            selectRows(explorer.getRoot(), ids);
        } finally {
            syncingSelection = false;
        }
    }

    private void selectRows(TreeItem<Entry> item, java.util.Set<String> ids) {
        if (item == null) {
            return;
        }
        if (item.getValue() != null && item.getValue().card() != null && ids.contains(item.getValue().card().id())) {
            explorer.getSelectionModel().select(item);
        }
        item.getChildren().forEach(child -> selectRows(child, ids));
    }

    private boolean syncingSelection;

    /** The card selected in the view that is showing. */
    private String selectedCard() {
        return kanbanTab.isSelected() ? kanbanView.selectedCard() : graphView.selectedCard();
    }

    private void onLayoutSetting(Layout layout) {
        if (graphView.currentLayout() == layout) {
            graphView.recomputeFollowingCenter();
        }
        saveSettings();
    }

    private void onViewSetting() {
        graphView.markDirty();
        saveSettings();
    }

    private void saveSettings() {
        attempt(() -> {
            Map<String, Object> settings = GraphSettingsWindow.collect(layouts, parameters);
            settings.put(SHOW_INNER_CARDS, showInnerCards);
            settings.put(FILE_DROP, fileDrop.name());
            settings.put(KANBAN, new HashMap<>(kanbanChoices));
            settings.put(CALENDAR_HIDDEN, new ArrayList<>(hiddenCalendars));
            settings.put(CALENDAR_MODE, calendarView.mode().name());
            settings.put(HIDDEN_VIEWS, new ArrayList<>(hiddenViews));
            vault.saveSettings(settings);
        });
    }

    private interface Action {
        void run() throws IOException;
    }

    /** Disk problems are shown in the status bar; the app keeps running. */
    private void attempt(Action action) {
        try {
            action.run();
        } catch (IOException e) {
            status.setText("Erro: " + e.getMessage());
        }
    }

    private static <T> StringConverter<T> named(Function<T, String> name) {
        return new StringConverter<>() {
            @Override
            public String toString(T item) {
                return item == null ? "" : name.apply(item);
            }

            @Override
            public T fromString(String text) {
                return null;
            }
        };
    }
}
