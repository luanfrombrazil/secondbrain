package io.github.luanfrombrazil.secondbrain.list;

import javafx.scene.paint.Color;

import java.util.Map;

/**
 * What the list shows of a card: one line, with a cell per column. Like the board, the list never
 * sees the model's Card.
 *
 * @param stateColor the dot before the title, as the stripe of the card
 * @param cells      by column key; a column the card has no value for is missing, and shows "—"
 */
public record ListRow(String id, String title, Color stateColor, Map<String, Cell> cells) {

    /**
     * @param text  what the cell shows
     * @param order what it sorts by: a number, a day or the text itself
     * @param color a dot before the text, such as the state's, or null
     */
    public record Cell(String text, Comparable<?> order, Color color) {

        public Cell(String text) {
            this(text, text == null ? null : text.toLowerCase(java.util.Locale.ROOT), null);
        }
    }
}
