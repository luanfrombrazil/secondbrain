package io.github.luanfrombrazil.secondbrain.flashcard;

import java.util.Locale;

/** How a flashcard asks (2.3.3). */
public enum Mode {
    BASIC("Frente e verso"), BOTH_WAYS("Dois sentidos"), CLOZE("Cloze"), TYPE_ANSWER("Digitar a resposta"),
    IMAGE_OCCLUSION("Oclusão de imagem");

    private final String label;

    Mode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public static Mode fromKey(Object key) {
        for (Mode mode : values()) {
            if (mode.key().equals(key)) {
                return mode;
            }
        }
        return BASIC;
    }
}
