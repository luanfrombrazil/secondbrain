package io.github.luanfrombrazil.secondbrain.graph.view.shape;

import io.github.luanfrombrazil.secondbrain.graph.view.camera.ZoomLevel;
import io.github.luanfrombrazil.secondbrain.graph.view.data.CardData;
import io.github.luanfrombrazil.secondbrain.graph.view.data.Look;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.TextAlignment;

/** Baralho: a cover, a ring with today's cards and the counts; the edges of the cards show below. */
final class DeckPainter implements ShapePainter {

    private static final Color EDGE_NEAR = Color.web("#27292c");
    private static final Color EDGE_FAR = Color.web("#232528");
    private static final double COVER = 40;

    @Override
    public void paint(Pen pen, CardData card, Frame f) {
        Look.Deck look = (Look.Deck) card.look();
        GraphicsContext g = pen.g();
        double e = f.e();
        double x = f.x();
        double y = f.y();
        double w = f.w();
        double h = f.h();
        double corner = f.px(10, 3);

        // The cards of the deck, peeking out below.
        double[][] edges = {{14, 7, 0}, {7, 3.5, 1}};
        for (double[] edge : edges) {
            g.setFill(edge[2] == 0 ? EDGE_FAR : EDGE_NEAR);
            g.fillRoundRect(x + edge[0] * e, y + h - corner, w - 2 * edge[0] * e, corner + edge[1] * e, corner, corner);
            if (f.level() != ZoomLevel.FAR) {
                g.setStroke(Pen.TRACK);
                g.setLineWidth(1);
                g.strokeRoundRect(x + edge[0] * e, y + h - corner, w - 2 * edge[0] * e, corner + edge[1] * e,
                        corner, corner);
            }
        }
        g.setFill(Pen.CARD);
        g.fillRoundRect(x, y, w, h, corner, corner);
        g.setFill(Pen.SELECTION_FILL);
        pen.topBand(x, y, w, COVER * e, corner / 2);
        pen.outline(f, x, y, w, h, corner);
        if (card.inError()) {
            pen.errorMarks(x, y, w, h, corner);
        }
        if (f.level() == ZoomLevel.FAR) {
            return;
        }

        double margin = 14 * e;
        icon(g, x + margin, y + COVER * e / 2, e);
        boolean near = f.level() == ZoomLevel.NEAR;
        pen.text(card.title(), x + margin + 22 * e, y + COVER * e / 2, w - 2 * margin - 22 * e,
                (near ? 14 : 17) * e, true, Pen.TEXT);

        int total = look.newCards() + look.learning() + look.review();
        double ringX = x + w - 36 * e;
        double ringY = y + 75 * e;
        ring(pen, look, total, ringX, ringY, 19 * e, Math.max(2, 5 * e));
        pen.mono(String.valueOf(total), ringX, ringY, 40 * e, (near ? 13 : 16) * e, Pen.TEXT, TextAlignment.CENTER);
        if (!near) {
            return;
        }
        String[] names = {"novas", "aprendendo", "revisão"};
        int[] counts = {look.newCards(), look.learning(), look.review()};
        Color[] colors = {Pen.IN_PROGRESS, Pen.AVAILABLE, Pen.DONE};
        for (int i = 0; i < 3; i++) {
            double rowY = y + (56 + i * 16) * e;
            double dot = 3.5 * e;
            g.setFill(colors[i]);
            g.fillOval(x + margin, rowY - dot, 2 * dot, 2 * dot);
            pen.text(names[i], x + margin + 13 * e, rowY, 80 * e, 11 * e, false, Pen.TEXT_DIM);
            pen.mono(String.valueOf(counts[i]), ringX - 34 * e, rowY, 30 * e, 11.5 * e, Pen.TEXT, TextAlignment.RIGHT);
        }
    }

    /** Two cards, one over the other. */
    private static void icon(GraphicsContext g, double x, double cy, double e) {
        g.setStroke(Pen.TEXT);
        g.setLineWidth(Math.max(1, 1.3 * e));
        g.strokeRoundRect(x + 4 * e, cy - 9 * e, 10 * e, 13 * e, 3 * e, 3 * e);
        g.setFill(Pen.SELECTION_FILL);
        g.fillRoundRect(x, cy - 5 * e, 10 * e, 13 * e, 3 * e, 3 * e);
        g.strokeRoundRect(x, cy - 5 * e, 10 * e, 13 * e, 3 * e, 3 * e);
    }

    /** Today's cards: one arc per kind, in its color, clockwise from the top. */
    private static void ring(Pen pen, Look.Deck look, int total, double cx, double cy, double r, double width) {
        GraphicsContext g = pen.g();
        g.setLineWidth(width);
        g.setStroke(Pen.TRACK);
        g.strokeOval(cx - r, cy - r, 2 * r, 2 * r);
        if (total == 0) {
            return;
        }
        int[] counts = {look.newCards(), look.learning(), look.review()};
        Color[] colors = {Pen.IN_PROGRESS, Pen.AVAILABLE, Pen.DONE};
        long kinds = java.util.Arrays.stream(counts).filter(c -> c > 0).count();
        double gap = kinds > 1 ? 6 : 0;
        double start = 90;
        g.setLineCap(StrokeLineCap.BUTT);
        for (int i = 0; i < 3; i++) {
            if (counts[i] == 0) {
                continue;
            }
            double extent = 360.0 * counts[i] / total;
            g.setStroke(colors[i]);
            g.strokeArc(cx - r, cy - r, 2 * r, 2 * r, start - gap / 2, -(extent - gap), ArcType.OPEN);
            start -= extent;
        }
        g.setLineCap(StrokeLineCap.SQUARE);
    }
}
