package io.github.luanfrombrazil.secondbrain.card;

import java.util.Locale;

/**
 * How the cards of a type are drawn (D-82). It changes only the drawing, never the rules.
 * Deck, flashcard and file are shapes of the app itself, so they are not offered here.
 */
public enum CardShape {
    CONTAINER, TOPIC, TASK, NOTE, VIDEO, PROJECT;

    /** The name written in the vault, such as {@code container}. */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Reads the vault's name; anything missing or unknown is a topic, the plain card. */
    public static CardShape fromKey(Object key) {
        if (key instanceof String text) {
            for (CardShape shape : values()) {
                if (shape.key().equalsIgnoreCase(text.strip())) {
                    return shape;
                }
            }
        }
        return TOPIC;
    }
}
