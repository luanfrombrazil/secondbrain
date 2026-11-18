package io.github.luanfrombrazil.secondbrain.calendar;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The calendar, in month or week (5.7). Each date of a card shows on its days as "name · card",
 * in the color of the card's track, and the dates of every track show together. At the side,
 * one box per track shows or hides its dates, and the cards without a date wait to be dragged
 * to a day.
 */
public final class CalendarView extends BorderPane {

    public enum Mode { MONTH, WEEK }

    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final int ENTRIES_PER_DAY = 4;
    private static final double HOUR_HEIGHT = 44;
    private static final double HOUR_LABEL_WIDTH = 52;
    private static final double SCROLL_BAR_WIDTH = 14;
    private static final String DATE_DRAG = "secondbrain-date:";
    private static final String CARD_DRAG = "secondbrain-card:";

    private final Label period = new Label();
    private final ToggleButton month = new ToggleButton("Mês");
    private final ToggleButton week = new ToggleButton("Semana");
    private final VBox side = new VBox(6);
    private CalendarSource source;
    private LocalDate shown = LocalDate.now();
    private Mode mode = Mode.MONTH;
    private Runnable onModeChange = () -> { };

    public CalendarView() {
        getStyleClass().add("calendar");
        setTop(header());
        side.setPadding(new Insets(12));
        side.setPrefWidth(220);
        side.getStyleClass().add("calendar-side");
        setLeft(side);
    }

    public void setSource(CalendarSource source) {
        this.source = source;
    }

    public Mode mode() {
        return mode;
    }

    /** Called when the user switches between month and week, so the choice can be saved. */
    public void setOnModeChange(Runnable action) {
        onModeChange = action;
    }

    public void setMode(Mode next) {
        mode = next;
        (next == Mode.MONTH ? month : week).setSelected(true);
        refresh();
    }

    public void showDay(LocalDate day) {
        shown = day;
        refresh();
    }

    public LocalDate shownDay() {
        return shown;
    }

    /** Draws everything again from the source. */
    public void refresh() {
        if (source == null) {
            return;
        }
        side();
        if (mode == Mode.MONTH) {
            YearMonth yearMonth = YearMonth.from(shown);
            String name = yearMonth.getMonth().getDisplayName(TextStyle.FULL_STANDALONE, PT_BR);
            period.setText(name + " de " + yearMonth.getYear());
            setCenter(monthGrid(yearMonth));
        } else {
            LocalDate monday = monday(shown);
            DateTimeFormatter format = DateTimeFormatter.ofPattern("d MMM", PT_BR);
            period.setText(monday.format(format) + " – " + monday.plusDays(6).format(format) + " de " + monday.getYear());
            setCenter(weekGrid(monday));
        }
    }

    private Node header() {
        Button previous = new Button("‹");
        previous.setOnAction(e -> step(-1));
        Button next = new Button("›");
        next.setOnAction(e -> step(1));
        Button today = new Button("Hoje");
        today.setOnAction(e -> showDay(LocalDate.now()));
        period.getStyleClass().add("calendar-period");
        ToggleGroup group = new ToggleGroup();
        month.setToggleGroup(group);
        week.setToggleGroup(group);
        month.setSelected(true);
        group.selectedToggleProperty().addListener((o, before, now) -> {
            if (now == null) {
                before.setSelected(true);
            } else {
                Mode chosen = now == month ? Mode.MONTH : Mode.WEEK;
                if (chosen != mode) {
                    mode = chosen;
                    refresh();
                    onModeChange.run();
                }
            }
        });
        HBox modes = new HBox(2, month, week);
        modes.getStyleClass().add("view-tabs");
        Pane space = new Pane();
        HBox.setHgrow(space, Priority.ALWAYS);
        HBox header = new HBox(8, today, previous, next, period, space, modes);
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(10, 14, 10, 14));
        header.getStyleClass().add("calendar-header");
        return header;
    }

    private void step(int direction) {
        shown = mode == Mode.MONTH ? shown.plusMonths(direction) : shown.plusWeeks(direction);
        refresh();
    }

    private void side() {
        side.getChildren().clear();
        Label calendars = new Label("Calendários");
        calendars.getStyleClass().add("group-title");
        side.getChildren().add(calendars);
        for (CalendarSource.TrackCalendar track : source.tracks()) {
            CheckBox box = new CheckBox(track.name());
            box.setSelected(track.visible());
            box.setGraphic(new Circle(5, track.color()));
            box.setOnAction(e -> source.trackShown(track.id(), box.isSelected()));
            side.getChildren().add(box);
        }
        Label undated = new Label("Sem data");
        undated.getStyleClass().add("group-title");
        side.getChildren().add(undated);
        List<CalendarSource.Undated> cards = source.undated();
        if (cards.isEmpty()) {
            Label none = new Label("Todos os cards deste nível têm data.");
            none.setWrapText(true);
            none.getStyleClass().add("label-text");
            side.getChildren().add(none);
        }
        for (CalendarSource.Undated card : cards) {
            Label label = new Label(card.title());
            label.setGraphic(new Circle(4, card.color()));
            label.getStyleClass().add("calendar-undated");
            label.setMaxWidth(Double.MAX_VALUE);
            label.setOnDragDetected(e -> {
                Dragboard board = label.startDragAndDrop(TransferMode.MOVE);
                ClipboardContent content = new ClipboardContent();
                content.putString(CARD_DRAG + card.id());
                board.setContent(content);
                e.consume();
            });
            label.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2) {
                    source.openCard(card.id());
                }
            });
            side.getChildren().add(label);
        }
    }

    private static LocalDate monday(LocalDate day) {
        return day.minusDays(day.getDayOfWeek().getValue() - 1);
    }

    private Map<LocalDate, List<CalendarEntry>> byDay(LocalDate from, LocalDate to) {
        return source.entries(from, to).stream()
                .sorted(Comparator.comparing((CalendarEntry e) -> e.time() == null ? LocalTime.MIN : e.time())
                        .thenComparing(CalendarEntry::label))
                .collect(Collectors.groupingBy(CalendarEntry::day));
    }

    private Node monthGrid(YearMonth yearMonth) {
        LocalDate first = monday(yearMonth.atDay(1));
        LocalDate last = first.plusDays(41);
        Map<LocalDate, List<CalendarEntry>> entries = byDay(first, last);
        GridPane grid = new GridPane();
        grid.getStyleClass().add("calendar-grid");
        for (int column = 0; column < 7; column++) {
            ColumnConstraints constraints = new ColumnConstraints();
            constraints.setPercentWidth(100.0 / 7);
            constraints.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().add(constraints);
            Label name = new Label(DayOfWeek.of(column + 1).getDisplayName(TextStyle.SHORT, PT_BR));
            name.getStyleClass().add("calendar-weekday");
            name.setMaxWidth(Double.MAX_VALUE);
            grid.add(name, column, 0);
        }
        grid.getRowConstraints().add(new RowConstraints());
        for (int row = 0; row < 6; row++) {
            RowConstraints constraints = new RowConstraints();
            constraints.setVgrow(Priority.ALWAYS);
            constraints.setPercentHeight(-1);
            grid.getRowConstraints().add(constraints);
            for (int column = 0; column < 7; column++) {
                LocalDate day = first.plusDays(row * 7L + column);
                grid.add(dayCell(day, YearMonth.from(day).equals(yearMonth), entries.getOrDefault(day, List.of())),
                        column, row + 1);
            }
        }
        return grid;
    }

    private Node dayCell(LocalDate day, boolean inMonth, List<CalendarEntry> entries) {
        Label number = new Label(String.valueOf(day.getDayOfMonth()));
        number.getStyleClass().add("calendar-day-number");
        if (day.equals(LocalDate.now())) {
            number.getStyleClass().add("today");
        }
        VBox cell = new VBox(3, number);
        cell.setPadding(new Insets(4));
        cell.getStyleClass().add("calendar-day");
        if (!inMonth) {
            cell.getStyleClass().add("outside");
        }
        cell.setMinHeight(90);
        entries.stream().limit(ENTRIES_PER_DAY).forEach(entry -> cell.getChildren().add(entry(entry, true)));
        if (entries.size() > ENTRIES_PER_DAY) {
            Label more = new Label("+" + (entries.size() - ENTRIES_PER_DAY));
            more.getStyleClass().add("label-text");
            cell.getChildren().add(more);
        }
        acceptDrops(cell, day, null, false);
        return cell;
    }

    private Node entry(CalendarEntry entry, boolean withTime) {
        String time = withTime && entry.time() != null ? entry.time() + " " : "";
        Label label = new Label((entry.done() ? "✓ " : "") + time + entry.label());
        label.getStyleClass().add("calendar-entry");
        label.setMaxWidth(Double.MAX_VALUE);
        label.setStyle("-fx-background-color: " + web(entry.color(), 0.28) + "; -fx-border-color: "
                + web(entry.color(), 1) + ";");
        label.setOnDragDetected(e -> {
            Dragboard board = label.startDragAndDrop(TransferMode.MOVE);
            ClipboardContent content = new ClipboardContent();
            content.putString(DATE_DRAG + entry.cardId() + "|" + entry.dateUid() + "|" + entry.start() + "|" + entry.day());
            board.setContent(content);
            e.consume();
        });
        label.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2) {
                source.openCard(entry.cardId());
            }
        });
        return label;
    }

    /**
     * A day of the month, an hour of the week, or the week's all-day band.
     *
     * @param hour     the hour the drop sets, or null to keep the time
     * @param clearTime the all-day band: a date dropped there loses its time
     */
    private void acceptDrops(Region target, LocalDate day, LocalTime hour, boolean clearTime) {
        target.setOnDragOver(e -> {
            if (dragged(e) != null) {
                e.acceptTransferModes(TransferMode.MOVE);
            }
            e.consume();
        });
        target.setOnDragEntered(e -> {
            if (dragged(e) != null) {
                target.getStyleClass().add("drop-target");
            }
        });
        target.setOnDragExited(e -> target.getStyleClass().remove("drop-target"));
        target.setOnDragDropped(e -> {
            String text = dragged(e);
            if (text == null) {
                e.setDropCompleted(false);
                return;
            }
            if (text.startsWith(CARD_DRAG)) {
                source.addDate(text.substring(CARD_DRAG.length()), day, hour);
            } else {
                String[] parts = text.substring(DATE_DRAG.length()).split("\\|");
                LocalDate start = LocalDate.parse(parts[2]);
                LocalDate grabbedDay = LocalDate.parse(parts[3]);
                // A date over several days keeps the day under the mouse where it is dropped.
                LocalDate newStart = start.plusDays(java.time.temporal.ChronoUnit.DAYS.between(grabbedDay, day));
                if (!newStart.equals(start)) {
                    source.moveDate(parts[0], parts[1], start, newStart);
                }
                if (hour != null || clearTime) {
                    source.setDateTime(parts[0], parts[1], hour);
                }
            }
            e.setDropCompleted(true);
            e.consume();
        });
    }

    private static String dragged(DragEvent e) {
        Dragboard board = e.getDragboard();
        if (!board.hasString()) {
            return null;
        }
        String text = board.getString();
        return text.startsWith(DATE_DRAG) || text.startsWith(CARD_DRAG) ? text : null;
    }

    /**
     * Seven equal columns, in the header and in the hours alike, so they line up: the header
     * keeps room on the right for the scroll bar of the hours.
     */
    private Node weekGrid(LocalDate monday) {
        Map<LocalDate, List<CalendarEntry>> entries = byDay(monday, monday.plusDays(6));
        Label band = new Label("dia todo");
        band.getStyleClass().add("label-text");
        band.setMinWidth(HOUR_LABEL_WIDTH);
        band.setPrefWidth(HOUR_LABEL_WIDTH);
        HBox head = new HBox(band);
        head.setAlignment(Pos.BOTTOM_LEFT);
        band.setPadding(new Insets(0, 0, 10, 4));
        head.setPadding(new Insets(0, SCROLL_BAR_WIDTH, 0, 0));

        VBox labels = new VBox();
        labels.setMinWidth(HOUR_LABEL_WIDTH);
        labels.setPrefWidth(HOUR_LABEL_WIDTH);
        for (int hour = 0; hour < 24; hour++) {
            Label text = new Label(String.format("%02d:00", hour));
            text.getStyleClass().add("label-text");
            text.setMinHeight(HOUR_HEIGHT);
            text.setPrefHeight(HOUR_HEIGHT);
            text.setAlignment(Pos.TOP_RIGHT);
            text.setMaxWidth(Double.MAX_VALUE);
            text.setPadding(new Insets(0, 6, 0, 0));
            labels.getChildren().add(text);
        }
        HBox body = new HBox(labels);

        for (int column = 0; column < 7; column++) {
            LocalDate day = monday.plusDays(column);
            List<CalendarEntry> ofDay = entries.getOrDefault(day, List.of());
            Label name = new Label(day.getDayOfWeek().getDisplayName(TextStyle.SHORT, PT_BR) + " " + day.getDayOfMonth());
            name.getStyleClass().add("calendar-weekday");
            if (day.equals(LocalDate.now())) {
                name.getStyleClass().add("today");
            }
            name.setMaxWidth(Double.MAX_VALUE);
            VBox allDay = new VBox(3);
            allDay.setPadding(new Insets(3));
            allDay.setMinHeight(34);
            allDay.getStyleClass().add("calendar-day");
            ofDay.stream().filter(e -> e.time() == null).forEach(e -> allDay.getChildren().add(entry(e, false)));
            acceptDrops(allDay, day, null, true);
            head.getChildren().add(equalColumn(new VBox(name, allDay)));

            VBox hours = new VBox();
            for (int hour = 0; hour < 24; hour++) {
                int slotHour = hour;
                VBox slot = new VBox(2);
                slot.setPadding(new Insets(2));
                slot.setMinHeight(HOUR_HEIGHT);
                slot.setPrefHeight(HOUR_HEIGHT);
                slot.getStyleClass().add("calendar-hour");
                ofDay.stream().filter(e -> e.time() != null && e.time().getHour() == slotHour)
                        .forEach(e -> slot.getChildren().add(entry(e, true)));
                acceptDrops(slot, day, LocalTime.of(hour, 0), false);
                hours.getChildren().add(slot);
            }
            body.getChildren().add(equalColumn(hours));
        }
        ScrollPane scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.ALWAYS);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("calendar-scroll");
        // Open at the start of a study day rather than at midnight.
        scroll.setVvalue(7.0 / 17);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        return new VBox(head, scroll);
    }

    /** Columns that all grow alike share the width equally. */
    private static Region equalColumn(Region column) {
        column.setMinWidth(60);
        column.setPrefWidth(0);
        column.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(column, Priority.ALWAYS);
        return column;
    }

    private static String web(Color color, double alpha) {
        return String.format(Locale.ROOT, "rgba(%d,%d,%d,%.2f)", Math.round(color.getRed() * 255),
                Math.round(color.getGreen() * 255), Math.round(color.getBlue() * 255), alpha);
    }
}
