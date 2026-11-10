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
