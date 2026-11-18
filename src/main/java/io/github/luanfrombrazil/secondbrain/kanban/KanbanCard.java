package io.github.luanfrombrazil.secondbrain.kanban;

import javafx.scene.paint.Color;

/**
 * What the board shows of a card. Like the graph, the board never sees the model's Card.
 *
 * @param stateColor the stripe always shows the state, whatever the board is grouped by
 * @param typeName   empty for a card without a type
 * @param inError    the system's error state (D-61)
 * @param dateLabel  the card's next date, as "Prova 1 · 28/11", or empty
 */
public record KanbanCard(String id, String title, Color stateColor, String typeName, double progress,
                         boolean showsProgress, int tasksDone, int tasksTotal, boolean inError, String dateLabel) {
}
