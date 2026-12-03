package io.github.luanfrombrazil.secondbrain.graph.view.shape;

import io.github.luanfrombrazil.secondbrain.graph.view.GraphRenderer.Control;
import io.github.luanfrombrazil.secondbrain.graph.view.data.CardData;
import io.github.luanfrombrazil.secondbrain.graph.view.data.Look;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.TextAlignment;

import java.util.ArrayList;
import java.util.List;

/**
 * The Módulo expanded (D-95, D-98), as in the screens: it grows in place to the right and down,
 * with the header on top (cap, title, date, progress, collapse and maximize), the content of the
 * Módulo and of every inner card in a column on the left, and the inner graph on the right.
 */
public final class ExpandedModule {

    /** The width of the opened Módulo, in world units. */
    public static final double WIDTH = 660;
    private static final double MIN_HEIGHT = 300;
    private static final double MAX_HEIGHT = 640;
    private static final double HEADER = 46;
    private static final double COLUMN = 250;
    private static final double ROW = 23;
    private static final double TALL_ROW = 34;
    private static final double SECTION_GAP = 30;
    private static final double BOX_W = 92;
    private static final double BOX_H = 26;

    private static final Color PLATE = Color.web("#18191b");
    private static final String COURSE = "M22 10L12 5L2 10L12 15L22 10Z M6 12V17C9 20 15 20 18 17V12";
    private static final String CALENDAR = "M19 4H5C3.9 4 3 4.9 3 6V20C3 21.1 3.9 22 5 22H19C20.1 22 21 21.1 21 20V6C21 4.9 20.1 4 19 4Z M16 2V6M8 2V6M3 10H21";
    private static final String DOCUMENT = "M14.5 2H6C4.9 2 4 2.9 4 4V20C4 21.1 4.9 22 6 22H18C19.1 22 20 21.1 20 20V7.5L14.5 2Z M14 2V8H20M16 13H8M16 17H8";

    private ExpandedModule() {
    }

    /** Whether the card opens as a Módulo instead of the plain panel. */
    public static boolean applies(CardData card) {
        return card.look() instanceof Look.Container;
    }

    /** The size of the opened Módulo in world units, {width, height}: as tall as its column needs. */
    public static double[] size(CardData card) {
        Look.Container look = (Look.Container) card.look();
        double height = HEADER + 14 + columnHeight(look) + 14;
        return new double[]{WIDTH, Math.max(MIN_HEIGHT, Math.min(MAX_HEIGHT, height))};
    }

    private static double columnHeight(Look.Container look) {
        double height = 0;
        for (Look.Section section : look.sections()) {
            if (section.items().isEmpty()) {
                continue;
            }
            height += section.title() == null ? 0 : SECTION_GAP;
            for (Look.Item item : section.items()) {
                height += item.task() >= 0 ? ROW : TALL_ROW;
            }
            height += 8;
        }
        return height;
    }

    /** Draws the opened Módulo in the frame, whose size is {@link #size}. */
    public static void paint(Pen pen, CardData card, Frame f) {
        Look.Container look = (Look.Container) card.look();
        GraphicsContext g = pen.g();
        double e = f.e();
        double x = f.x();
        double y = f.y();
        double w = f.w();
        double h = f.h();
        double corner = Math.max(3, 16 * e);

        // The tab, then the body with the blue border of an open card.
        double tabH = 12 * e;
        g.setFill(card.stateColor());
        g.fillRoundRect(x, y - tabH, 108 * e, tabH + corner, corner * 0.6, corner * 0.6);
        g.setFill(Pen.CARD);
        g.fillRoundRect(x, y, w, h, corner, corner);
        g.setFill(card.stateColor());
        pen.topBand(x, y, w, Math.max(2, 4 * e), corner / 2);
        g.setStroke(Pen.SELECTION);
        g.setLineWidth(2);
        g.strokeRoundRect(x, y, w, h, corner, corner);

        double margin = 16 * e;
        double headerY = y + HEADER * e / 2 + 2 * e;
        icon(g, COURSE, x + margin, headerY - 7 * e, 15 * e, Pen.TEXT_DIM);
        double titleX = x + margin + 23 * e;
        double titleSize = 15 * e;
        double titleW = Math.min(260 * e, pen.textWidth(card.title(), titleSize, true, 260 * e));
        pen.text(card.title(), titleX, headerY, 260 * e, titleSize, true, Pen.TEXT);
        // Where the title is: a second slow click there renames the Módulo.
        f.control(Control.Kind.TITLE, -1, titleX - 4 * e, headerY - 12 * e, Math.max(titleW, 140 * e) + 8 * e, 24 * e);
        double after = titleX + titleW + 12 * e;
        if (look.date() != null) {
            double chipH = 17 * e;
            double textW = pen.textWidth(look.date(), 10.5 * e, false, 160 * e);
            g.setFill(Pen.ELEVATED);
            g.fillRoundRect(after, headerY - chipH / 2, textW + 26 * e, chipH, 6 * e, 6 * e);
            icon(g, CALENDAR, after + 5 * e, headerY - 5 * e, 10 * e, Pen.TEXT_DIM);
            pen.text(look.date(), after + 19 * e, headerY, 170 * e, 10.5 * e, false, Pen.TEXT_DIM);
            after += textW + 36 * e;
        }
        if (look.total() > 0) {
            pen.bar(after, headerY - 2 * e, 130 * e, Math.max(2, 4 * e), (double) look.done() / look.total(), Pen.DONE);
            pen.mono(look.done() + "/" + look.total(), after + 140 * e, headerY, 50 * e, 11 * e, Pen.TEXT_DIM,
                    TextAlignment.LEFT);
        }
        // Collapse (the arrow up) and open the inner graph, at the right of the header.
        double buttonY = headerY;
        double maxX = x + w - margin - 8 * e;
        drawMaximize(pen, f, maxX, buttonY);
        double collapseX = maxX - 26 * e;
        drawCollapse(pen, f, collapseX, buttonY);

        double top = y + HEADER * e;
        g.setStroke(Pen.BORDER);
        g.setLineWidth(1);
        g.strokeLine(x, top, x + w, top);
        double columnRight = x + COLUMN * e;
        g.strokeLine(columnRight, top, columnRight, y + h);

        drawColumn(pen, f, look, x + margin, top + 14 * e, COLUMN * e - 2 * margin, y + h - 10 * e);

        double plateX = columnRight + 12 * e;
        double plateY = top + 12 * e;
        double plateW = x + w - 12 * e - plateX;
        double plateH = y + h - 12 * e - plateY;
        g.setFill(PLATE);
        g.fillRoundRect(plateX, plateY, plateW, plateH, 10 * e, 10 * e);
        drawInnerGraph(pen, look, plateX, plateY, plateW, plateH, e);
    }

    /** The Módulo's own lines first, then a titled block per inner card; what does not fit ends in "…". */
    private static void drawColumn(Pen pen, Frame f, Look.Container look, double x, double y, double w, double bottom) {
        GraphicsContext g = pen.g();
        double e = f.e();
        double row = y;
        boolean first = true;
        for (Look.Section section : look.sections()) {
            // An inner card with nothing in it is only in the graph on the right.
            if (section.items().isEmpty()) {
                continue;
            }
            if (section.title() != null) {
                if (!first) {
                    g.setStroke(Pen.BORDER);
                    g.setLineWidth(1);
                    g.strokeLine(x - 16 * e, row + 2 * e, x + w + 16 * e, row + 2 * e);
                }
                if (row + SECTION_GAP * e > bottom) {
                    pen.text("…", x, row + 12 * e, w, 12 * e, false, Pen.TEXT_FAINT);
                    return;
                }
                double cy = row + 17 * e;
                g.setFill(section.color() == null ? Pen.TEXT_FAINT : section.color());
                g.fillOval(x, cy - 3 * e, 6 * e, 6 * e);
                pen.text(section.title(), x + 12 * e, cy, w - 12 * e, 11 * e, false, Pen.TEXT_DIM);
                row += SECTION_GAP * e;
            }
            first = false;
            for (Look.Item item : section.items()) {
                double height = (item.task() >= 0 ? ROW : TALL_ROW) * e;
                if (row + height > bottom) {
                    pen.text("…", x, row + 8 * e, w, 12 * e, false, Pen.TEXT_FAINT);
                    return;
                }
                if (item.task() >= 0) {
                    drawTask(pen, f, item, x, row + height / 2, w);
                } else {
                    icon(g, "calendar".equals(item.icon()) ? CALENDAR : DOCUMENT, x, row + 4 * e, 13 * e, Pen.TEXT_DIM);
                    pen.text(item.text(), x + 22 * e, row + 10 * e, w - 22 * e, 12.5 * e, false, Pen.TEXT);
                    if (item.detail() != null) {
                        pen.text(item.detail(), x + 22 * e, row + 25 * e, w - 22 * e, 10 * e, false, Pen.TEXT_FAINT);
                    }
                }
                row += height;
            }
            row += 8 * e;
        }
    }

    private static void drawTask(Pen pen, Frame f, Look.Item item, double x, double cy, double w) {
        GraphicsContext g = pen.g();
        double e = f.e();
        double side = 12 * e;
        double target = Math.max(16, side + 6 * e);
        boolean hovered = f.controlFor(item.cardId(), Control.Kind.TASK, item.task(),
                x + side / 2 - target / 2, cy - target / 2, target, target);
        if (item.done()) {
            g.setFill(Pen.DONE);
            g.fillRoundRect(x, cy - side / 2, side, side, 3 * e, 3 * e);
            pen.check(x + side / 2, cy, side * 0.6, Pen.TEXT, Math.max(1, 1.5 * e));
        } else {
            g.setStroke(hovered ? Pen.TEXT : Pen.TEXT_DIM);
            g.setLineWidth(1);
            g.strokeRoundRect(x, cy - side / 2, side, side, 3 * e, 3 * e);
        }
        double size = 12.5 * e;
        double textX = x + side + 9 * e;
        double room = w - side - 9 * e;
        pen.text(item.text(), textX, cy, room, size, false, item.done() ? Pen.TEXT_FAINT : Pen.TEXT);
        if (item.done()) {
            g.setStroke(Pen.TEXT_FAINT);
            g.setLineWidth(Math.max(0.8, e));
            g.strokeLine(textX, cy, textX + Math.min(room, pen.textWidth(item.text(), size, false, room)), cy);
        }
    }

    /**
     * The inner graph: one box per inner card, in the column of its chain of prerequisites, with
     * the connections: straight between a card and its only follower, curved where the path forks
     * or joins, never crossing over a box.
     */
    private static void drawInnerGraph(Pen pen, Look.Container look, double x, double y, double w, double h, double e) {
        List<Look.Dot> dots = look.preview();
        if (dots.isEmpty()) {
            return;
        }
        List<List<Integer>> columns = new ArrayList<>();
        for (int i = 0; i < dots.size(); i++) {
            int column = Math.max(0, dots.get(i).column());
            while (columns.size() <= column) {
                columns.add(new ArrayList<>());
            }
            columns.get(column).add(i);
        }
        int tallest = columns.stream().mapToInt(List::size).max().orElse(1);
        double boxW = BOX_W * e;
        double boxH = BOX_H * e;
        double gapX = columns.size() <= 1 ? 0 : Math.min(150 * e, (w - 40 * e - boxW) / (columns.size() - 1));
        double scale = 1;
        if (gapX < boxW + 26 * e && columns.size() > 1) {
            // Too many columns for the plate: everything shrinks so the graph still fits whole.
            scale = Math.max(0.45, (w - 40 * e) / (columns.size() * (boxW + 26 * e)));
            boxW *= scale;
            boxH *= scale;
            gapX = (w - 40 * e - boxW) / (columns.size() - 1);
        }
        double gapY = Math.min(54 * e * scale, (h - 30 * e - boxH) / Math.max(1, tallest - 1));
        double startX = x + (w - (boxW + gapX * Math.max(0, columns.size() - 1))) / 2;
        double[] bx = new double[dots.size()];
        double[] by = new double[dots.size()];
        for (int c = 0; c < columns.size(); c++) {
            List<Integer> column = columns.get(c);
            for (int r = 0; r < column.size(); r++) {
                bx[column.get(r)] = startX + c * gapX;
                by[column.get(r)] = y + h / 2 + (r - (column.size() - 1) / 2.0) * gapY - boxH / 2;
            }
        }
        GraphicsContext g = pen.g();
        int[] outgoing = new int[dots.size()];
        int[] incoming = new int[dots.size()];
        for (Look.Link link : look.links()) {
            outgoing[link.from()]++;
            incoming[link.to()]++;
        }
        g.setStroke(Pen.alpha(Pen.TEXT_FAINT, 0.9));
        g.setFill(Pen.alpha(Pen.TEXT_FAINT, 0.9));
        g.setLineWidth(Math.max(0.8, 1.2 * e));
        for (Look.Link link : look.links()) {
            double x1 = bx[link.from()] + boxW;
            double y1 = by[link.from()] + boxH / 2;
            double x2 = bx[link.to()];
            double y2 = by[link.to()] + boxH / 2;
            g.beginPath();
            g.moveTo(x1, y1);
            boolean curved = outgoing[link.from()] >= 2 || incoming[link.to()] >= 2;
            double head = Math.max(3, 5 * e);
            if (curved && x2 > x1) {
                double mid = (x1 + x2) / 2;
                g.bezierCurveTo(mid, y1, mid, y2, x2 - head, y2);
            } else {
                g.lineTo(x2 - head, y2);
            }
            g.stroke();
            g.fillPolygon(new double[]{x2, x2 - head, x2 - head}, new double[]{y2, y2 - head * 0.6, y2 + head * 0.6}, 3);
        }
        for (int i = 0; i < dots.size(); i++) {
            Look.Dot dot = dots.get(i);
            double r = 4 * e;
            g.setFill(Pen.CARD);
            g.fillRoundRect(bx[i], by[i], boxW, boxH, r, r);
            g.setStroke(Pen.BORDER);
            g.setLineWidth(1);
            g.strokeRoundRect(bx[i], by[i], boxW, boxH, r, r);
            g.setFill(dot.color());
            g.fillRoundRect(bx[i] + 1, by[i] + 1, boxW - 2, Math.max(1.5, 2 * e), r, r);
            pen.text(dot.title(), bx[i] + 8 * e * scale, by[i] + boxH / 2 + 1, boxW - 12 * e * scale,
                    10.5 * e * scale, false, Pen.TEXT);
        }
    }

    private static void drawCollapse(Pen pen, Frame f, double cx, double cy) {
        double e = f.e();
        double size = 18 * e;
        double target = Math.max(16, size);
        GraphicsContext g = pen.g();
        if (f.control(Control.Kind.EXPAND, -1, cx - target / 2, cy - target / 2, target, target)) {
            g.setFill(Color.web("#ffffff", 0.08));
            g.fillRoundRect(cx - size / 2, cy - size / 2, size, size, size / 3, size / 3);
        }
        double arm = 4.5 * e;
        g.setStroke(Pen.TEXT_DIM);
        g.setLineWidth(Math.max(1, 1.5 * e));
        g.strokePolyline(new double[]{cx - arm, cx, cx + arm}, new double[]{cy + arm / 2, cy - arm / 2, cy + arm / 2}, 3);
    }

    private static void drawMaximize(Pen pen, Frame f, double cx, double cy) {
        double e = f.e();
        double size = 18 * e;
        double target = Math.max(16, size);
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
    }

    private static void icon(GraphicsContext g, String path, double x, double y, double size, Color color) {
        g.save();
        g.translate(x, y);
        g.scale(size / 24, size / 24);
        g.setStroke(color);
        g.setLineWidth(2);
        g.setLineCap(StrokeLineCap.ROUND);
        g.setLineJoin(StrokeLineJoin.ROUND);
        g.beginPath();
        g.appendSVGPath(path);
        g.stroke();
        g.restore();
    }
}
