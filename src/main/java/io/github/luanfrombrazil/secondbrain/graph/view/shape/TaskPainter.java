package io.github.luanfrombrazil.secondbrain.graph.view.shape;

import io.github.luanfrombrazil.secondbrain.graph.view.GraphRenderer.Control;
import io.github.luanfrombrazil.secondbrain.graph.view.camera.ZoomLevel;
import io.github.luanfrombrazil.secondbrain.graph.view.data.CardData;
import io.github.luanfrombrazil.secondbrain.graph.view.data.Look;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

/** Atividade: a ticket, with a stub showing the deadline, a perforation, the tasks and a countdown. */
final class TaskPainter implements ShapePainter {

    private static final double STUB = 58;
    private static final double NOTCH = 6;
    private static final int MAX_TASKS = 2;
    private static final Locale PORTUGUESE = Locale.of("pt", "BR");

    @Override
    public void paint(Pen pen, CardData card, Frame f) {
        Look.Task look = (Look.Task) card.look();
        GraphicsContext g = pen.g();
        double e = f.e();
        double x = f.x();
        double y = f.y();
        double w = f.w();
        double h = f.h();
        double r = f.px(10, 3);
        double n = f.px(NOTCH, 2);
        double stubX = x + STUB * e;

        g.setFill(Pen.CARD);
        ticket(x, y, w, h, r, stubX, n).fill(g);
        g.setFill(Pen.alpha(card.stateColor(), 0.16));
        stub(x, y, h, r, stubX, n).fill(g);
        if (pen.prepareOutline(f)) {
            ticket(x, y, w, h, r, stubX, n).stroke(g);
        }
        if (card.inError()) {
            pen.errorMarks(x, y, w, h, r);
        }
        if (f.level() == ZoomLevel.FAR) {
            return;
        }

        // The perforation.
        g.setStroke(Pen.BORDER);
        g.setLineWidth(1);
        g.setLineDashes(Math.max(2, 3 * e), Math.max(2, 3 * e));
        g.strokeLine(stubX, y + n + 3 * e, stubX, y + h - n - 3 * e);
        g.setLineDashes((double[]) null);

        double stubCenter = x + STUB * e / 2;
        if (look.done()) {
            pen.check(stubCenter, y + h / 2, 22 * e, Pen.DONE, Math.max(1.5, 3 * e));
        } else if (look.due() == null) {
            pen.centered("—", stubCenter, y + h / 2, 20 * e, true, Pen.TEXT_DIM);
        } else {
            pen.centered(String.valueOf(look.due().getDayOfMonth()), stubCenter, y + h / 2 - 7 * e, 24 * e, true,
                    Pen.TEXT);
            pen.mono(month(look.due()), stubCenter, y + h / 2 + 15 * e, STUB * e, 9.5 * e, Pen.TEXT_DIM,
                    TextAlignment.CENTER);
        }

        double left = stubX + 12 * e;
        double right = x + w - 14 * e;
        if (f.level() == ZoomLevel.MEDIUM) {
            title(pen, card, look, left, y + h / 2, right - left, 17 * e, e);
            return;
        }

        // The circle to mark it done, then the title.
        double circleY = y + 24 * e;
        double radius = 6.5 * e;
        double circleX = left + radius;
        if (look.done()) {
            g.setFill(Pen.DONE);
            g.fillOval(circleX - radius, circleY - radius, 2 * radius, 2 * radius);
            pen.check(circleX, circleY, 7 * e, Pen.TEXT, Math.max(1, 1.4 * e));
        } else {
            g.setStroke(Pen.TEXT_DIM);
            g.setLineWidth(Math.max(1, 1.2 * e));
            g.strokeOval(circleX - radius, circleY - radius, 2 * radius, 2 * radius);
        }
        double titleX = left + 2 * radius + 7 * e;
        title(pen, card, look, titleX, circleY, right - titleX, 14 * e, e);

        List<CardData.Task> tasks = card.tasks();
        for (int i = 0; i < Math.min(MAX_TASKS, tasks.size()); i++) {
            drawTask(pen, f, tasks.get(i), i, left, y + (46 + i * 16) * e, right - left);
        }
        if (!tasks.isEmpty()) {
            pen.mono(card.tasksDone() + "/" + tasks.size(), right, y + h - 13 * e, 40 * e, 10.5 * e, Pen.TEXT_DIM,
                    TextAlignment.RIGHT);
        }
        if (!look.done() && look.due() != null) {
            chip(pen, countdown(look.due(), LocalDate.now()), left, y + h - 13 * e, e,
                    ChronoUnit.DAYS.between(LocalDate.now(), look.due()));
        }
    }

    private static void title(Pen pen, CardData card, Look.Task look, double x, double y, double width, double size,
                              double e) {
        pen.text(card.title(), x, y, width, size, true, look.done() ? Pen.TEXT_DIM : Pen.TEXT);
        if (look.done()) {
            double length = Math.min(width, pen.textWidth(card.title(), size, true, width));
            pen.g().setStroke(Pen.TEXT_DIM);
            pen.g().setLineWidth(Math.max(0.8, e));
            pen.g().strokeLine(x, y, x + length, y);
        }
    }

    private static void drawTask(Pen pen, Frame f, CardData.Task task, int index, double x, double y, double width) {
        double e = f.e();
        double side = 8 * e;
        double target = Math.max(14, side + 8 * e);
        boolean hovered = f.control(Control.Kind.TASK, index, x + side / 2 - target / 2, y - target / 2, target, target);
        GraphicsContext g = pen.g();
        g.setStroke(hovered ? Pen.TEXT : Pen.TEXT_DIM);
        g.setLineWidth(1);
        g.strokeRect(x, y - side / 2, side, side);
        if (task.done()) {
            g.setFill(Pen.DONE);
            g.fillRect(x + 2 * e, y - side / 2 + 2 * e, side - 4 * e, side - 4 * e);
        }
        double size = 11 * e;
        double textX = x + 14 * e;
        double room = width - 14 * e;
        pen.text(task.text(), textX, y, room, size, false, Pen.TEXT_DIM);
        if (task.done()) {
            g.setStroke(Pen.TEXT_DIM);
            g.setLineWidth(Math.max(0.8, e));
            g.strokeLine(textX, y, textX + Math.min(room, pen.textWidth(task.text(), size, false, room)), y);
        }
    }

    /** The countdown: amber on the day, red once it is late. */
    private static void chip(Pen pen, String phrase, double x, double centerY, double e, long days) {
        double size = 10 * e;
        double width = pen.textWidth(phrase, size, false, 200 * e) + 14 * e;
        double height = 15 * e;
        Color fill = days < 0 ? Pen.alpha(Pen.BLOCKED, 0.2) : days == 0 ? Pen.alpha(Pen.AVAILABLE, 0.25) : Pen.ELEVATED;
        Color text = days < 0 ? Color.web("#f08a8d") : days == 0 ? Color.web("#e0b450") : Pen.TEXT_DIM;
        pen.g().setFill(fill);
        pen.g().fillRoundRect(x, centerY - height / 2, width, height, height, height);
        pen.text(phrase, x + 7 * e, centerY, width, size, false, text);
    }

    /** "hoje", "amanhã", "em 4 dias", "ontem", "há 3 dias". */
    static String countdown(LocalDate due, LocalDate today) {
        long days = ChronoUnit.DAYS.between(today, due);
        if (days == 0) {
            return "hoje";
        }
        if (days == 1) {
            return "amanhã";
        }
        if (days == -1) {
            return "ontem";
        }
        return days > 0 ? "em " + days + " dias" : "há " + -days + " dias";
    }

    private static String month(LocalDate day) {
        String name = day.getMonth().getDisplayName(TextStyle.SHORT, PORTUGUESE).replace(".", "");
        return name.toUpperCase(PORTUGUESE);
    }

    /** The whole ticket: rounded corners and a half-circle notch at each end of the perforation. */
    private static Pen.Outline ticket(double x, double y, double w, double h, double r, double stubX, double n) {
        Pen.Outline o = new Pen.Outline();
        o.arc(x + r, y + r, r, Math.PI, 1.5 * Math.PI, 5);
        o.arc(stubX, y, n, Math.PI, 0, 8);
        o.arc(x + w - r, y + r, r, 1.5 * Math.PI, 2 * Math.PI, 5);
        o.arc(x + w - r, y + h - r, r, 0, 0.5 * Math.PI, 5);
        o.arc(stubX, y + h, n, 0, -Math.PI, 8);
        o.arc(x + r, y + h - r, r, 0.5 * Math.PI, Math.PI, 5);
        return o;
    }

    /** The part left of the perforation. */
    private static Pen.Outline stub(double x, double y, double h, double r, double stubX, double n) {
        Pen.Outline o = new Pen.Outline();
        o.arc(x + r, y + r, r, Math.PI, 1.5 * Math.PI, 5);
        o.arc(stubX, y, n, Math.PI, 0.5 * Math.PI, 4);
        o.arc(stubX, y + h, n, -0.5 * Math.PI, -Math.PI, 4);
        o.arc(x + r, y + h - r, r, 0.5 * Math.PI, Math.PI, 5);
        return o;
    }
}
