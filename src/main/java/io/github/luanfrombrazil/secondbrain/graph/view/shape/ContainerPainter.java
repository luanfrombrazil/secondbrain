package io.github.luanfrombrazil.secondbrain.graph.view.shape;

import io.github.luanfrombrazil.secondbrain.graph.view.GraphRenderer.Control;
import io.github.luanfrombrazil.secondbrain.graph.view.camera.ZoomLevel;
import io.github.luanfrombrazil.secondbrain.graph.view.data.CardData;
import io.github.luanfrombrazil.secondbrain.graph.view.data.Look;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

import java.util.ArrayList;
import java.util.List;

/** Disciplina: a binder with a tab in the state's color, a pile behind and the inner graph as dots. */
final class ContainerPainter implements ShapePainter {

    private static final Color PILE_NEAR = Color.web("#27292c");
    private static final Color PILE_FAR = Color.web("#232528");
    private static final Color PILE_BORDER = Color.web("#3a3c41");
    private static final double TAB_WIDTH = 86;
    private static final double TAB_HEIGHT = 12;
    private static final int MAX_COLUMNS = 9;
    private static final int MAX_ROWS = 4;

    @Override
    public void paint(Pen pen, CardData card, Frame f) {
        Look.Container look = (Look.Container) card.look();
        GraphicsContext g = pen.g();
        double e = f.e();
        double x = f.x();
        double y = f.y();
        double w = f.w();
        double h = f.h();
        double corner = f.px(16, 3);

        // The pile: two cards behind, 4 and 8 units down and to the right.
        for (int layer = 2; layer >= 1; layer--) {
            double shift = 4 * layer * e;
            g.setFill(layer == 2 ? PILE_FAR : PILE_NEAR);
            g.fillRoundRect(x + shift, y + shift, w, h, corner, corner);
            if (f.level() != ZoomLevel.FAR) {
                g.setStroke(PILE_BORDER);
                g.setLineWidth(1);
                g.strokeRoundRect(x + shift, y + shift, w, h, corner, corner);
            }
        }
        // The tab rises from behind the card; its lower part is covered by the body.
        double tabHeight = TAB_HEIGHT * e;
        g.setFill(card.stateColor());
        g.fillRoundRect(x, y - tabHeight, TAB_WIDTH * e, tabHeight + corner, corner * 0.6, corner * 0.6);

        g.setFill(Pen.CARD);
        g.fillRoundRect(x, y, w, h, corner, corner);
        g.setFill(card.stateColor());
        pen.topBand(x, y, w, f.px(4, 2), corner / 2);
        pen.outline(f, x, y, w, h, corner);
        if (card.inError()) {
            pen.errorMarks(x, y, w, h, corner);
        }
        if (f.level() == ZoomLevel.FAR) {
            return;
        }

        double margin = 14 * e;
        double barY = y + h - 14 * e;
        String count = look.done() + "/" + look.total();
        double countWidth = 34 * e;
        if (look.total() > 0) {
            pen.bar(x + margin, barY, w - 2 * margin - countWidth, f.px(5, 2),
                    (double) look.done() / look.total(), Pen.DONE);
            pen.mono(count, x + w - margin, barY + f.px(5, 2) / 2, countWidth, 10.5 * e, Pen.TEXT_DIM,
                    TextAlignment.RIGHT);
        }
        if (f.level() == ZoomLevel.MEDIUM) {
            pen.text(card.title(), x + margin, y + 42 * e, w - 2 * margin, 21 * e, true, Pen.TEXT);
            return;
        }
        double room = w - 2 * margin;
        if (card.hasInnerGraph()) {
            room -= drawMaximize(pen, f, x + w - margin - 9 * e, y + 26 * e);
        }
        pen.text(card.title(), x + margin, y + 26 * e, room, 15 * e, true, Pen.TEXT);
        drawPreview(pen, look.preview(), x + margin, y + 42 * e, w - 2 * margin, 36 * e, e);
    }

    /** The inner graph in miniature: one dot per card, in the column it has inside. */
    private static void drawPreview(Pen pen, List<Look.Dot> dots, double x, double y, double w, double h, double e) {
        if (dots.isEmpty()) {
            return;
        }
        List<List<Look.Dot>> columns = new ArrayList<>();
        for (Look.Dot dot : dots) {
            int column = Math.min(MAX_COLUMNS - 1, Math.max(0, dot.column()));
            while (columns.size() <= column) {
                columns.add(new ArrayList<>());
            }
            columns.get(column).add(dot);
        }
        double step = Math.min(22 * e, w / Math.max(1, columns.size()));
        double radius = Math.max(1.5, 3.4 * e);
        double rowStep = Math.min(10 * e, h / MAX_ROWS);
        GraphicsContext g = pen.g();
        double[] previousYs = null;
        double previousX = 0;
        for (int c = 0; c < columns.size(); c++) {
            List<Look.Dot> column = columns.get(c);
            int rows = Math.min(MAX_ROWS, column.size());
            double cx = x + radius + c * step;
            double[] ys = new double[rows];
            for (int r = 0; r < rows; r++) {
                ys[r] = y + h / 2 + (r - (rows - 1) / 2.0) * rowStep;
            }
            if (previousYs != null && previousYs.length > 0 && rows > 0) {
                // A faint thread between neighbouring columns, so the dots read as a graph.
                g.setStroke(Pen.alpha(Pen.TEXT_FAINT, 0.35));
                g.setLineWidth(Math.max(0.6, 0.9 * e));
                g.strokeLine(previousX, previousYs[previousYs.length / 2], cx, ys[rows / 2]);
            }
            for (int r = 0; r < rows; r++) {
                g.setFill(column.get(r).color());
                g.fillOval(cx - radius, ys[r] - radius, 2 * radius, 2 * radius);
            }
            previousYs = ys;
            previousX = cx;
        }
    }

    /** The button that opens the inner graph: two corners pointing outwards. Returns the width it takes. */
    private static double drawMaximize(Pen pen, Frame f, double cx, double cy) {
        double e = f.e();
        double size = 18 * e;
        double target = Math.max(14, size);
        GraphicsContext g = pen.g();
        if (f.control(Control.Kind.MAXIMIZE, -1, cx - target / 2, cy - target / 2, target, target)) {
            g.setFill(Color.web("#ffffff", 0.08));
            g.fillRoundRect(cx - size / 2, cy - size / 2, size, size, size / 3, size / 3);
        }
        double half = 5 * e;
        double tick = 2.8 * e;
        g.setStroke(Pen.TEXT_DIM);
        g.setLineWidth(Math.max(1, 1.4 * e));
        g.strokePolyline(new double[]{cx - half, cx - half, cx - half + tick},
                new double[]{cy - half + tick, cy - half, cy - half}, 3);
        g.strokePolyline(new double[]{cx + half - tick, cx + half, cx + half},
                new double[]{cy + half, cy + half, cy + half - tick}, 3);
        return size + 6 * e;
    }
}
