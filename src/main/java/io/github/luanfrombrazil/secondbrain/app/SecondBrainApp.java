package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.vault.Vault;
import io.github.luanfrombrazil.secondbrain.vault.VaultInUseException;
import javafx.application.Application;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Stage;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.prefs.Preferences;

/** Opens the last vault, or asks for one. */
public class SecondBrainApp extends Application {

    private static final String LAST_VAULT = "lastVault";

    private final Preferences preferences = Preferences.userNodeForPackage(SecondBrainApp.class);
    private final Label message = new Label();
    private Stage window;
    private Vault vault;
    private MainView mainView;

    @Override
    public void start(Stage stage) {
        io.github.luanfrombrazil.secondbrain.ui.Fonts.load();
        window = stage;
        // The app draws its own title bar (as VS Code and Obsidian do); WindowFrame moves,
        // resizes and snaps the window in its place.
        window.initStyle(javafx.stage.StageStyle.UNDECORATED);
        Scene scene = new Scene(startScreen(), 1500, 900);
        scene.getStylesheets().add(getClass().getResource("secondbrain.css").toExternalForm());
        io.github.luanfrombrazil.secondbrain.ui.WindowFrame.makeResizable(window, scene);
        window.setTitle("SecondBrain");
        window.setScene(scene);
        window.show();

        String last = preferences.get(LAST_VAULT, null);
        if (last != null && Files.isDirectory(Path.of(last))) {
            openVault(Path.of(last));
        }
    }

    private Parent startScreen() {
        Label title = new Label("SecondBrain");
        title.getStyleClass().add("group-title");
        Button create = new Button("Criar novo acervo");
        create.setOnAction(e -> chooseFolder("Diretório"));
        Button open = new Button("Abrir uma pasta existente");
        open.setOnAction(e -> chooseFolder("Escolha a pasta do acervo"));
        message.getStyleClass().add("label-text");
        VBox box = new VBox(12, title, create, open, message);
        box.setAlignment(Pos.CENTER);

        // Before a vault is open the window still needs its bar: drag, minimize, maximize, Sair.
        Label name = new Label("SecondBrain");
        name.getStyleClass().add("label-text");
        javafx.scene.layout.Pane space = new javafx.scene.layout.Pane();
        javafx.scene.layout.HBox.setHgrow(space, javafx.scene.layout.Priority.ALWAYS);
        Button quit = new Button("Sair");
        quit.getStyleClass().add("danger-button");
        quit.setOnAction(e -> javafx.application.Platform.exit());
        javafx.scene.layout.HBox bar = new javafx.scene.layout.HBox(6, name, space, quit, MainView.windowButtons());
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().addAll("track-bar", "start-bar");
        io.github.luanfrombrazil.secondbrain.ui.WindowFrame.makeDraggable(bar);
        javafx.scene.layout.BorderPane screen = new javafx.scene.layout.BorderPane(box);
        screen.setTop(bar);
        screen.getStyleClass().add("app-frame");
        return screen;
    }

    private void chooseFolder(String title) {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(title);
        File folder = chooser.showDialog(window);
        if (folder != null) {
            openVault(folder.toPath());
        }
    }

    private void openVault(Path folder) {
        try {
            vault = Vault.open(folder);
            mainView = new MainView(vault);
            window.getScene().setRoot(mainView);
            window.setTitle("SecondBrain · " + folder.getFileName());
            preferences.put(LAST_VAULT, folder.toString());
        } catch (VaultInUseException e) {
            message.setText("Acervo em uso por outra instância.");
        } catch (IOException e) {
            message.setText("Não foi possível abrir o acervo: " + e.getMessage());
        }
    }

    @Override
    public void stop() throws IOException {
        if (mainView != null) {
            mainView.close();
        }
        if (vault != null) {
            vault.close();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
