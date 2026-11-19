package io.github.luanfrombrazil.secondbrain.ui;

import javafx.scene.text.Font;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Roboto and JetBrains Mono travel inside the app (under the Apache and the
 * SIL Open Font licenses, next to the files), so they look the same on any machine.
 */
public final class Fonts {

    private static final List<String> FILES = List.of("Roboto-Regular.ttf", "Roboto-Medium.ttf", "Roboto-Bold.ttf",
            "Roboto-Italic.ttf", "JetBrainsMono-Regular.ttf", "JetBrainsMono-Bold.ttf");
    private static boolean loaded;

    private Fonts() {
    }

    /** Registers the fonts once, before any style sheet asks for them. */
    public static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        for (String file : FILES) {
            try (InputStream in = Fonts.class.getResourceAsStream("/io/github/luanfrombrazil/secondbrain/fonts/" + file)) {
                if (in != null) {
                    Font.loadFont(in, 13);
                }
            } catch (IOException e) {
                // the system font takes its place
            }
        }
    }
}
