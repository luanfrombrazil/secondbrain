package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.card.CardShape;
import io.github.luanfrombrazil.secondbrain.card.CardType;
import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.vault.Vault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which shapes a card may take (D-109). */
class ShapeRulesTest {

    @TempDir
    Path root;

    @Test
    void aCardWithAnInnerGraphIsOnlyAModule() throws Exception {
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Cálculo");
            LevelEditor editor = new LevelEditor(vault, track);
            Card module = editor.createCard("Módulo", null);
            Card inner = editor.createCard("Dentro", null);
            track.cards().remove(inner);
            module.innerCards().add(inner);
            assertTrue(ShapeRules.allowed(module, CardShape.CONTAINER));
            for (CardShape shape : List.of(CardShape.TOPIC, CardShape.TASK, CardShape.NOTE, CardShape.VIDEO)) {
                assertFalse(ShapeRules.allowed(module, shape), shape.name());
            }
            editor.setShape(module, CardShape.TASK);
            assertEquals(CardShape.CONTAINER, TrackGraphBridge.shape(track, module));
        }
    }

    @Test
    void onlyACardWithAVideoIsAVideo() throws Exception {
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Cálculo");
            LevelEditor editor = new LevelEditor(vault, track);
            Card plain = editor.createCard("Sem vídeo", null);
            assertFalse(ShapeRules.allowed(plain, CardShape.VIDEO));
            for (CardShape shape : List.of(CardShape.CONTAINER, CardShape.TOPIC, CardShape.TASK, CardShape.NOTE)) {
                assertTrue(ShapeRules.allowed(plain, shape), shape.name());
            }
            editor.setShape(plain, CardShape.VIDEO);
            assertFalse(TrackGraphBridge.shape(track, plain) == CardShape.VIDEO);

            Card video = editor.createCard("Com vídeo", null);
            editor.addVideo(video, "https://www.youtube.com/watch?v=dQw4w9WgXcQ");
            assertTrue(ShapeRules.allowed(video, CardShape.VIDEO));
            editor.setShape(video, CardShape.VIDEO);
            assertEquals(CardShape.VIDEO, TrackGraphBridge.shape(track, video));
            // The last video taken away, the card stops being a Vídeo.
            editor.removeVideo(video, 0);
            assertEquals(CardShape.TOPIC, TrackGraphBridge.shape(track, video));
        }
    }

    @Test
    void severalCardsGetOnlyWhatEveryOneAllows() throws Exception {
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Cálculo");
            LevelEditor editor = new LevelEditor(vault, track);
            Card plain = editor.createCard("A", null);
            Card video = editor.createCard("B", null);
            editor.addVideo(video, "https://www.youtube.com/watch?v=dQw4w9WgXcQ");
            assertFalse(ShapeRules.allowed(List.of(plain, video), CardShape.VIDEO));
            assertTrue(ShapeRules.allowed(List.of(plain, video), CardShape.TASK));
            assertFalse(ShapeRules.allowed(List.of(), CardShape.TASK));
        }
    }

    @Test
    void aTypeNeverForcesAShapeTheCardCannotHave() throws Exception {
        try (Vault vault = Vault.open(root)) {
            Track track = vault.createTrack("Cálculo");
            track.types().add(new CardType("aula", "Aula", "video", List.of(), CardShape.VIDEO));
            track.types().add(new CardType("lista", "Lista", "task", List.of(), CardShape.TASK));
            LevelEditor editor = new LevelEditor(vault, track);
            Card plain = editor.createCard("Sem vídeo", null);
            editor.setShape(plain, CardShape.NOTE);
            editor.setType(plain, "aula");
            assertEquals("aula", plain.typeId());
            assertEquals(CardShape.NOTE, TrackGraphBridge.shape(track, plain));

            Card module = editor.createCard("Módulo", null);
            Card inner = editor.createCard("Dentro", null);
            track.cards().remove(inner);
            module.innerCards().add(inner);
            editor.setType(module, "lista");
            assertEquals(CardShape.CONTAINER, TrackGraphBridge.shape(track, module));

            Card task = editor.createCard("Tarefa", null);
            editor.setType(task, "lista");
            assertEquals(CardShape.TASK, TrackGraphBridge.shape(track, task));
        }
    }
}
