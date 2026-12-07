package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.card.CardShape;
import io.github.luanfrombrazil.secondbrain.property.VideosProperty;

import java.util.Collection;

/**
 * Which shapes a card may take (D-105, D-111): a shape is offered only when the card has what the
 * shape shows. The menus, the card editor and the change of type all ask here.
 * <ul>
 *     <li>A card with an inner graph is a Módulo, and nothing else.</li>
 *     <li>Vídeo shows the thumbnail and the play of a video: only a card with a video.</li>
 *     <li>Módulo, Assunto, Atividade and Nota show what any card has (the title, the note, the
 *     state, the tasks and dates it may still get), so they are always offered.</li>
 * </ul>
 */
final class ShapeRules {

    private ShapeRules() {
    }

    static boolean allowed(Card card, CardShape shape) {
        if (!card.innerCards().isEmpty()) {
            return shape == CardShape.CONTAINER;
        }
        return shape != CardShape.VIDEO || hasVideo(card);
    }

    /** For several cards: only what is allowed for every one of them. */
    static boolean allowed(Collection<Card> cards, CardShape shape) {
        return !cards.isEmpty() && cards.stream().allMatch(card -> allowed(card, shape));
    }

    static boolean hasVideo(Card card) {
        return card.property(VideosProperty.class).map(p -> !p.videos().isEmpty()).orElse(false);
    }
}
