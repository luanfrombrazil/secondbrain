package io.github.luanfrombrazil.secondbrain.graph.view.data;

import javafx.scene.paint.Color;

import java.util.List;

/**
 * What the graph shows of a card. In phase 2 this comes from the real model.
 *
 * @param weight  from 0 to 1; sets the size of the dot
 * @param details the other properties, listed only when the card is expanded
 * @param isFile  a file placed in the graph, drawn as a file instead of a card
 * @param inError the system's error state (D-61): drawn faint red with a dashed border
 * @param look    the shape it is drawn with (D-82)
 */
public record CardData(String id, String title, Color stateColor, double progress, double weight,
                       List<Task> tasks, List<Detail> details, boolean hasInnerGraph, boolean showsProgress,
                       boolean inError, boolean isFile, Look look) {

    public CardData {
        if (look == null) {
            look = isFile ? new Look.File(Look.File.extensionOf(title), null) : Look.TOPIC;
        }
    }

    public CardData(String id, String title, Color stateColor, double progress, double weight,
                    List<Task> tasks, List<Detail> details, boolean hasInnerGraph, boolean showsProgress,
                    boolean inError, boolean isFile) {
        this(id, title, stateColor, progress, weight, tasks, details, hasInnerGraph, showsProgress, inError, isFile,
                null);
    }

    /** One line of the checklist. */
    public record Task(String text, boolean done) {
    }

    /** One property of the expanded card, such as "Tipo: Disciplina". */
    public record Detail(String label, String value) {
    }

    public int tasksDone() {
        return (int) tasks.stream().filter(Task::done).count();
    }

    public CardData withLook(Look newLook) {
        return new CardData(id, title, stateColor, progress, weight, tasks, details, hasInnerGraph, showsProgress,
                inError, isFile, newLook);
    }
}
