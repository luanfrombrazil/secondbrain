package io.github.luanfrombrazil.secondbrain.graph.view.shape;

import io.github.luanfrombrazil.secondbrain.graph.view.GraphRenderer.Control;
import io.github.luanfrombrazil.secondbrain.graph.view.camera.ZoomLevel;
import io.github.luanfrombrazil.secondbrain.graph.view.data.CardData;
import io.github.luanfrombrazil.secondbrain.graph.view.data.Look;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.paint.Color;
import javafx.scene.paint.ImagePattern;

import java.util.List;

/**
 * Vídeo: the thumbnail over the whole card, with a play button that opens the video in the browser,
 * its length, the check that marks it done, and a dark strip with the title and the channel.
 */
final class VideoPainter implements ShapePainter {

    private static final Color STRIP = Color.web("#1e1f22", 0.9);
    private static final Color SHADE = Color.web("#000000", 0.22);
    private static final Color SHADE_DONE = Color.web("#1e1f22", 0.55);
    private static final Color BUTTON = Color.web("#000000", 0.55);
    private static final Color BUTTON_HOVER = Color.web("#000000", 0.8);
    private static final double STATE = 4;
    private static final double MARGIN = 12;

    @Override
    public void paint(Pen pen, CardData card, Frame f) {
        Look.Video look = (Look.Video) card.look();
        GraphicsContext g = pen.g();
        double e = f.e();
        double x = f.x();
        double y = f.y();
        double w = f.w();
        double h = f.h();
        double corner = f.px(16, 3);

        boolean far = f.level() == ZoomLevel.FAR;
        Image picture = far ? null : look.ready();
        if (picture == null) {
            g.setFill(Pen.CARD);
        } else {
            // It covers the card, cut to keep its proportions; a pattern follows the corners without a clip.
            double scale = Math.max(w / picture.getWidth(), h / picture.getHeight());
            double pw = picture.getWidth() * scale;
            double ph = picture.getHeight() * scale;
            g.setFill(new ImagePattern(picture, x + (w - pw) / 2, y + (h - ph) / 2, pw, ph, false));
        }
        g.fillRoundRect(x, y, w, h, corner, corner);
        if (picture != null) {
            g.setFill(look.done() ? SHADE_DONE : SHADE);
            g.fillRoundRect(x, y, w, h, corner, corner);
        }

        double stripTop = h;
        if (!far) {
            boolean near = f.level() == ZoomLevel.NEAR;
            double size = (near ? 12.5 : 16) * e;
            double line = size * 1.25;
            double room = w - 2 * MARGIN * e;
            // The lines are counted for the plain font; the bold one is a little wider.
            List<String> title = pen.lines(look.title() == null ? card.title() : look.title(), room * 0.93, size, false, 2);
            boolean channel = near && look.channel() != null;
            double strip = title.size() * line + (channel ? 14 * e : 0) + 10 * e;
            stripTop = h - strip;
            strip(g, x, y + stripTop, w, strip, corner / 2);
            for (int i = 0; i < title.size(); i++) {
                pen.text(title.get(i), x + MARGIN * e, y + stripTop + 5 * e + (i + 0.5) * line, room, size, true,
                        look.done() ? Pen.TEXT_DIM : Pen.TEXT);
            }
            if (channel) {
                pen.text(look.channel(), x + MARGIN * e, y + h - 12 * e, room, 10.5 * e, false, Pen.TEXT_DIM);
            }
            f.control(Control.Kind.TITLE, -1, x + MARGIN * e - 4 * e, y + stripTop + 5 * e, room + 8 * e, title.size() * line);
            if (near) {
                double middle = y + (STATE * e + stripTop) / 2;
                play(pen, f, look, x + w / 2, middle, 14 * e);
                if (look.duration() != null) {
                    duration(pen, look.duration(), x + w - 8 * e, y + stripTop - 10 * e, e);
                }
                check(pen, f, look.done(), x + w - 16 * e, y + 18 * e, 8 * e);
            } else if (picture == null) {
                triangle(g, x + w / 2, y + (STATE * e + stripTop) / 2, 9 * e, Pen.TEXT_DIM);
            }
        } else {
            triangle(g, x + w / 2, y + h / 2, 16 * e, Pen.TEXT_DIM);
        }

        g.setFill(card.stateColor());
        pen.topBand(x, y, w, f.px(STATE, 2), corner / 2);
        pen.outline(f, x, y, w, h, corner);
        if (card.inError()) {
            pen.errorMarks(x, y, w, h, corner);
        }
    }

    private static void strip(GraphicsContext g, double x, double y, double w, double h, double r) {
        g.setFill(STRIP);
        new Pen.Outline().add(x, y).add(x + w, y).arc(x + w - r, y + h - r, r, 0, 0.5 * Math.PI, 6)
                .arc(x + r, y + h - r, r, 0.5 * Math.PI, Math.PI, 6).fill(g);
    }

    private static void play(Pen pen, Frame f, Look.Video look, double x, double y, double radius) {
        boolean hovered = look.link() != null
                && f.control(Control.Kind.PLAY, -1, x - radius, y - radius, 2 * radius, 2 * radius);
        GraphicsContext g = pen.g();
        g.setFill(hovered ? BUTTON_HOVER : BUTTON);
        g.fillOval(x - radius, y - radius, 2 * radius, 2 * radius);
        triangle(g, x, y, radius * 0.5, Color.WHITE);
    }

    private static void triangle(GraphicsContext g, double x, double y, double size, Color color) {
        g.setFill(color);
        g.fillPolygon(new double[]{x - size * 0.7, x - size * 0.7, x + size}, new double[]{y - size, y + size, y}, 3);
    }

    private static void duration(Pen pen, String length, double right, double middle, double e) {
        double size = 10 * e;
        double width = pen.textWidth(length, size, true, 200 * e) + 8 * e;
        GraphicsContext g = pen.g();
        g.setFill(BUTTON_HOVER);
        g.fillRoundRect(right - width, middle - 7 * e, width, 14 * e, 6 * e, 6 * e);
        pen.centered(length, right - width / 2, middle, size, true, Color.WHITE);
    }

    private static void check(Pen pen, Frame f, boolean done, double x, double y, double radius) {
        double target = Math.max(16, 2 * radius + 6 * f.e());
        boolean hovered = f.control(Control.Kind.DONE, -1, x - target / 2, y - target / 2, target, target);
        GraphicsContext g = pen.g();
        g.setFill(done ? Pen.DONE : hovered ? BUTTON_HOVER : BUTTON);
        g.fillOval(x - radius, y - radius, 2 * radius, 2 * radius);
        if (!done) {
            g.setStroke(Color.WHITE);
            g.setLineWidth(Math.max(1, 1.2 * f.e()));
            g.strokeOval(x - radius, y - radius, 2 * radius, 2 * radius);
        }
        pen.check(x, y, radius * 0.9, Color.WHITE, Math.max(1, 1.5 * f.e()));
    }
}
