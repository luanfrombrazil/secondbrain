package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.graph.Edge;
import io.github.luanfrombrazil.secondbrain.track.Track;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TrackGraphBridgeTest {

    @Test
    void aMissingNoteOrADeletedStateLeavesTheCardInError() {
        Track track = new Track("t", "T", "#fff", "t");
        Card lost = new Card("a", "Sumiu", "t/sumiu.tex");
        track.cards().add(lost);
        java.util.Map<Card, String> none = new java.util.HashMap<>();
        assertEquals(true, TrackGraphBridge.build(track, track.cards(), none::get).cards().get("a").inError());
    }

    @Test
    void theExpandedCardListsTasksWithTheirMarksAndTheOtherProperties() {
        Track track = new Track("t", "T", "#fff", "t");
        track.states().add(new io.github.luanfrombrazil.secondbrain.track.StateOption(
                "doing", "Em andamento", "#4f8fea", io.github.luanfrombrazil.secondbrain.track.StateOption.Category.IN_PROGRESS));
        track.types().add(new io.github.luanfrombrazil.secondbrain.card.CardType("course", "Disciplina", "book", List.of()));
        Card card = new Card("a", "Cálculo II", "t/calculo-ii.tex");
        card.setTypeId("course");
        var tasks = new io.github.luanfrombrazil.secondbrain.property.TasksProperty();
        tasks.tasks().add(new io.github.luanfrombrazil.secondbrain.property.TasksProperty.Task("Lista 1", false));
        tasks.tasks().add(new io.github.luanfrombrazil.secondbrain.property.TasksProperty.Task("Lista 2", true));
        card.properties().add(new io.github.luanfrombrazil.secondbrain.property.StateProperty("doing"));
        card.properties().add(tasks);
        card.properties().add(new io.github.luanfrombrazil.secondbrain.property.TextProperty("Professor", "Ana"));
        track.cards().add(card);

        var data = TrackGraphBridge.build(track, track.cards(), c -> "").cards().get("a");

        assertEquals(List.of(new io.github.luanfrombrazil.secondbrain.graph.view.data.CardData.Task("Lista 1", false),
                new io.github.luanfrombrazil.secondbrain.graph.view.data.CardData.Task("Lista 2", true)), data.tasks());
        assertEquals(1, data.tasksDone());
        assertEquals(List.of(
                new io.github.luanfrombrazil.secondbrain.graph.view.data.CardData.Detail("Tipo", "Disciplina"),
                new io.github.luanfrombrazil.secondbrain.graph.view.data.CardData.Detail("Estado", "Em andamento"),
                new io.github.luanfrombrazil.secondbrain.graph.view.data.CardData.Detail("Professor", "Ana")), data.details());
    }

    @Test
    void aNoteCommandBecomesALinkToTheCardWithThatFileName() {
        Track track = new Track("t", "T", "#fff", "t");
        Card calculus = new Card("a", "Cálculo I", "t/calculo-i.tex");
        Card statistics = new Card("b", "Estatística", "t/estatistica.tex");
        track.cards().addAll(List.of(calculus, statistics));
        Map<Card, String> notes = Map.of(
                calculus, "Ver \\nota{estatistica}{Estatística} e \\nota{nao-existe}{x} e \\nota{calculo-i}{eu}.",
                statistics, "");

        TrackGraphBridge.View view = TrackGraphBridge.build(track, track.cards(), notes::get);

        assertEquals(List.of(new Edge("a", "b")), view.graph().links());
    }
}
