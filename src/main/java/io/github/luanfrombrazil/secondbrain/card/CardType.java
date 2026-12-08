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

    public CardType withIcon(String newIcon) {
        return new CardType(id, name, newIcon, initialProperties, shape);
    }

    /** The icon the type shows: its own, or the one of the shape its cards start with. */
    public String shownIcon() {
        return icon != null && !icon.isBlank() ? icon : shapeIcon(shape);
    }

    /** The icon of each shape, for a type without its own and for a plain card. */
    public static String shapeIcon(CardShape shape) {
        return switch (shape == null ? CardShape.TOPIC : shape) {
            case CONTAINER -> "group";
            case TASK -> "check-square";
            case NOTE -> "note";
            case VIDEO -> "video";
            case PROJECT -> "git-branch";
            default -> "card";
        };
    }
}
