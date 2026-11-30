package io.github.luanfrombrazil.secondbrain.graph;

/**
 * What the layouts need to know about a card.
 *
 * @param folder plain folder of the card, or null; only attracts its cards in the force layout
 * @param fixed  point where the loose card was created, or null
 * @param column the column the user chose in the dependency layout, or null for automatic (D-83)
 */
public record Node(String id, String folder, Point fixed, Integer column) {

    public static final double WIDTH = 220;
    public static final double HEIGHT = 110;

    public Node(String id, String folder, Point fixed) {
        this(id, folder, fixed, null);
    }

    public Node withoutFixed() {
        return new Node(id, folder, null, column);
    }

    public Node withColumn(Integer newColumn) {
        return new Node(id, folder, fixed, newColumn);
    }
}
