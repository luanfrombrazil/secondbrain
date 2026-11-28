package io.github.luanfrombrazil.secondbrain.card;

import java.util.List;

/**
 * A preset for new cards: the name, icon and shape are shared, the properties are copied on creation.
 *
 * @param initialProperties the kinds of property a new card of this type starts with
 * @param shape             how the cards of this type are drawn (D-82)
 */
public record CardType(String id, String name, String icon, List<String> initialProperties, CardShape shape) {

    public CardType {
        shape = shape == null ? CardShape.TOPIC : shape;
    }

    public CardType(String id, String name, String icon, List<String> initialProperties) {
        this(id, name, icon, initialProperties, CardShape.TOPIC);
    }

    public CardType withShape(CardShape newShape) {
        return new CardType(id, name, icon, initialProperties, newShape);
    }
}
