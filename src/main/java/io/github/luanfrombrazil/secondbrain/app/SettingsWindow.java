package io.github.luanfrombrazil.secondbrain.app;

import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Configurações in a window of its own (modelagem 5.10): the categories on the left and the
 * chosen one on the right. Each page is built again when it is chosen, so it always shows what
 * is saved now.
 */
final class SettingsWindow {

    static final String GENERAL = "Geral";
    static final String TYPES = "Tipos de card";
    static final String STATES = "Estados e seleções";
    static final String LATEX = "LaTeX";
    static final String EDITOR = "Editor";
    static final String DEFAULT_VIEW = "Visualização padrão";
    static final String GRAPH = "Grafo";
    static final String CALENDAR = "Calendário";
    static final String MODULES = "Módulos";
    static final String LIBRARY = "Biblioteca";
    static final String APPEARANCE = "Aparência";
    static final String SHORTCUTS = "Atalhos";

    /** The categories, in the order of the modelagem. */
    static final List<String> CATEGORIES = List.of(GENERAL, TYPES, STATES, LATEX, EDITOR, DEFAULT_VIEW, GRAPH,
            CALENDAR, MODULES, LIBRARY, APPEARANCE, SHORTCUTS);

    private final Stage stage = new Stage();
    private final ListView<String> categories = new ListView<>();
    private final ScrollPane content = new ScrollPane();
    private final Map<String, Supplier<Node>> pages;

    /** @param pages what each category shows, by its name; a category without a page is left out */
    SettingsWindow(Window owner, List<String> stylesheets, Map<String, Supplier<Node>> pages) {
        this.pages = new LinkedHashMap<>(pages);
        categories.getItems().setAll(CATEGORIES.stream().filter(pages::containsKey).toList());
        categories.getStyleClass().add("settings-categories");
        categories.setPrefWidth(200);
        categories.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item);
            }
        });
        categories.getSelectionModel().selectedItemProperty().addListener((o, was, now) -> showPage(now));
        content.setFitToWidth(true);
        content.getStyleClass().add("settings-content");
        BorderPane root = new BorderPane(content);
        root.setLeft(categories);
        root.getStyleClass().add("settings-window");
        Scene scene = new Scene(root, 820, 560);
        scene.getStylesheets().addAll(stylesheets);
        io.github.luanfrombrazil.secondbrain.ui.PopupGuard.install(scene);
        stage.initOwner(owner);
        stage.setTitle("Configurações");
        stage.setScene(scene);
    }

    /** Shows the window at that category, or brings it to the front there when it is open. */
    void show(String category) {
        String chosen = pages.containsKey(category) ? category : categories.getItems().getFirst();
        if (chosen.equals(categories.getSelectionModel().getSelectedItem())) {
            showPage(chosen);
        } else {
            categories.getSelectionModel().select(chosen);
        }
        stage.show();
        stage.toFront();
    }

    /** Builds the page that is showing again, after something changed outside the window. */
    void refresh() {
        if (stage.isShowing()) {
            showPage(categories.getSelectionModel().getSelectedItem());
        }
    }

    void hide() {
        stage.hide();
    }

    /** For tests: the window's scene, to take a picture of it. */
    Scene scene() {
        return stage.getScene();
    }

    boolean isShowing() {
        return stage.isShowing();
    }

    private void showPage(String category) {
        if (category == null) {
            return;
        }
        Label title = new Label(category);
        title.getStyleClass().add("settings-title");
        VBox page = new VBox(12, title, pages.get(category).get());
        page.setPadding(new Insets(18, 22, 22, 22));
        content.setContent(page);
        content.setVvalue(0);
    }
}
