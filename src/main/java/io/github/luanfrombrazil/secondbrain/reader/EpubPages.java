package io.github.luanfrombrazil.secondbrain.reader;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.scene.text.TextFlow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * An EPUB set in the reader's own page style. In single and double page the chapter is cut
 * into pages at line boundaries, so no line is ever split between two pages; in scroll mode
 * the chapters follow one another as one continuous text.
 */
final class EpubPages implements Pages {

    private final List<EpubBook.Chapter> chapters;
    private final StackPane root = new StackPane();
    private final HBox spread = new HBox(64);
    private final PageWindow left = new PageWindow();
    private final PageWindow right = new PageWindow();
    private final ScrollPane scroll = new ScrollPane();
    private final List<Runnable> listeners = new ArrayList<>();
    private ReaderSettings settings = ReaderSettings.DEFAULT;
    private int chapter;
    /** The first page shown, from 0, inside the chapter. */
    private int page;
    /** Where to land once the chapter has been cut into pages, as a fraction of it. */
    private double pending = -1;
    /**
     * The exact place the reader was sent to, kept while the page stays the one it landed on: going
     * from one page to two and back, or to the scroll, does not round the place to a page start.
     */
    private Position anchor;
    private int anchorPage = -1;
    private final List<Region> chapterStarts = new ArrayList<>();
    /** The chapter set in the page windows, and with which settings; -1 when they must be set again. */
    private int builtChapter = -1;
    private ReaderSettings builtSettings;

    EpubPages(List<EpubBook.Chapter> chapters) {
        this.chapters = chapters.isEmpty() ? List.of(new EpubBook.Chapter("Vazio",
                List.of(new EpubBook.Block(0, "Sem texto.")))) : chapters;
        spread.setAlignment(Pos.CENTER);
        spread.setMinWidth(0);
        root.setMinWidth(0);
        spread.getChildren().setAll(left);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("reader-scroll");
        scroll.vvalueProperty().addListener((o, a, b) -> {
            if (settings.mode() == ReaderSettings.Mode.SCROLL && !adjusting && scrollWanted == null) {
                chapter = chapterAtScroll();
                fire();
                queueExtend();
            }
        });
        left.onCut(this::afterCut);
        root.getChildren().setAll(spread);
        root.setPadding(new Insets(40, 0, 40, 0));
        // The margins are a share of the room: the column follows the width of the reader.
        resized.setOnFinished(e -> apply(settings));
        root.widthProperty().addListener((o, a, b) -> {
            if (settings != null && Math.abs(b.doubleValue() - a.doubleValue()) > 1) {
                resized.playFromStart();
            }
        });
    }

    private final javafx.animation.PauseTransition resized = new javafx.animation.PauseTransition(javafx.util.Duration.millis(180));

    @Override
    public Node node() {
        return root;
    }

    @Override
    public void apply(ReaderSettings value) {
        Position before = position();
        settings = value;
        // New settings or a new width: the chapter is set and cut again.
        builtChapter = -1;
        if (value.mode() == ReaderSettings.Mode.SCROLL) {
            // Only the chapter being read is set now; its neighbors come in as the scroll nears them.
            if (scroll.getContent() == null) {
                scrollBox.setAlignment(Pos.TOP_CENTER);
                scrollBox.setPadding(new Insets(20, 0, 120, 0));
                StackPane center = new StackPane(scrollBox, scrollLayer);
                StackPane.setAlignment(scrollBox, Pos.TOP_CENTER);
                StackPane.setAlignment(scrollLayer, Pos.TOP_LEFT);
                scroll.setContent(center);
            }
            if (!scrollAttached) {
                scrollLayer.attach(scroll);
                scrollAttached = true;
            }
            loadScroll(Math.max(0, Math.min(chapters.size() - 1, before.chapter())));
            root.getChildren().setAll(scroll);
            root.setPadding(Insets.EMPTY);
        } else {
            root.getChildren().setAll(spread);
            root.setPadding(new Insets(40, 0, 40, 0));
            spread.getChildren().setAll(value.mode() == ReaderSettings.Mode.DOUBLE ? List.of(left, right) : List.of(left));
            double width = columnWidth();
            left.setPageWidth(width);
            right.setPageWidth(width);
        }
        go(before);
    }

    /**
     * The width of the column of text. Without margins it is all the room of the reader, less a
     * little gutter, and half of it for each page side by side.
     */
    private double columnWidth() {
        boolean twoPages = settings.mode() == ReaderSettings.Mode.DOUBLE;
        double room = root.getWidth() > 0 ? root.getWidth() : 1000;
        double page = twoPages ? (room - 120) / 2 : room - 64;
        // Never wider than the room, so the pages side by side always fit in the reader.
        return Math.max(1, Math.min(page, Math.max(280, settings.margins().columnFor(page))));
    }

    /** One chapter set in the page style: headings, numbered in the LaTeX style, and paragraphs. */
    private VBox column(int index) {
        ReaderSettings.Style style = settings.style();
        Font body = Font.font(style.body(), settings.size());
        // The spacing is a multiple of the size, whatever room the font itself leaves between lines.
        Text probe = new Text("Ag");
        probe.setFont(body);
        double lineGap = Math.max(0, settings.size() * settings.spacing().lines - probe.getLayoutBounds().getHeight());
        VBox column = new VBox();
        column.getStyleClass().add("reader-column");
        double width = columnWidth();
        column.setPrefWidth(width);
        column.setMaxWidth(width);
        column.setMinWidth(width);
        int section = 0;
        boolean firstParagraph = true;
        javafx.scene.paint.Color accent = javafx.scene.paint.Color.web("#b5523b");
        double size = settings.size();
        int blockIndex = -1;
        for (EpubBook.Block block : chapters.get(index).blocks()) {
            blockIndex++;
            if (block.heading()) {
                section++;
                headings(column, style, block, index, section, accent);
                firstParagraph = true;
                continue;
            }
            Text text = new Text(block.text());
            text.setFont(body);
            text.setFill(settings.theme().ink);
            TextFlow paragraph = new TextFlow();
            boolean indented = style != ReaderSettings.Style.MODERN;
            // Every style but the modern ebook indents its paragraphs, except the first after a heading.
            if (indented && !firstParagraph) {
                Region indent = new Region();
                indent.setPrefWidth(size * 1.5);
                indent.setMinWidth(size * 1.5);
                paragraph.getChildren().add(indent);
            }
            if (style == ReaderSettings.Style.CLASSIC && firstParagraph && !block.text().isEmpty()) {
                // The classic book opens the chapter with a large red initial.
                Text initial = new Text(block.text().substring(0, 1));
                initial.setFont(Font.font(style.body(), size * 2.6));
                initial.setFill(accent);
                text.setText(block.text().substring(1));
                paragraph.getChildren().add(initial);
            }
            paragraph.getChildren().add(text);
            paragraph.setLineSpacing(lineGap);
            paragraph.setTextAlignment(settings.justified() ? TextAlignment.JUSTIFY : TextAlignment.LEFT);
            // The modern ebook separates paragraphs with space; the others only by the indent.
            paragraph.setPadding(new Insets(0, 0, indented ? lineGap : size * 0.9, 0));
            // Its place in the book, for selecting and marking: the indent counts as one character.
            paragraph.getProperties().put(SelectionLayer.CHAPTER, index);
            paragraph.getProperties().put(SelectionLayer.BLOCK, blockIndex);
            paragraph.getProperties().put(SelectionLayer.OFFSET, indented && !firstParagraph ? 1 : 0);
            paragraph.getProperties().put(SelectionLayer.TEXT, block.text());
            column.getChildren().add(paragraph);
            firstParagraph = false;
        }
        return column;
    }

    /**
     * The heading of each page style, as in the screens: LaTeX with the number above in red and a
     * bold serif title; the classic book with a centered italic line, a centered title and an
     * ornament; the modern ebook with a plain bold title; the textbook with a red kicker under a
     * rule and the number in red beside a sans-serif title.
     */
    private void headings(VBox column, ReaderSettings.Style style, EpubBook.Block block, int index, int section,
                          javafx.scene.paint.Color accent) {
        double size = settings.size();
        javafx.scene.paint.Color ink = settings.theme().ink;
        javafx.scene.paint.Color faint = ink.deriveColor(0, 1, 1, 0.6);
        String number = (index + 1) + (section > 1 ? "." + (section - 1) : "");
        double scale = block.level() == 1 ? 1.65 : block.level() == 2 ? 1.35 : 1.12;
        double top = section > 1 ? size * 1.4 : 0;
        switch (style) {
            case CLASSIC -> {
                Text line = new Text("Capítulo " + (index + 1) + (section > 1 ? " · Seção " + (section - 1) : ""));
                line.setFont(Font.font(style.body(), javafx.scene.text.FontPosture.ITALIC, size * 0.8));
                line.setFill(faint);
                column.getChildren().add(keep(new TextFlow(line), TextAlignment.CENTER, top, size * 0.4));
                Text title = new Text(block.text());
                title.setFont(Font.font(style.body(), size * scale * 1.05));
                title.setFill(ink);
                column.getChildren().add(keep(new TextFlow(title), TextAlignment.CENTER, 0, size * 0.3));
                Text ornament = new Text("❧");
                ornament.setFont(Font.font(style.body(), size));
                ornament.setFill(faint);
                column.getChildren().add(keep(new TextFlow(ornament), TextAlignment.CENTER, 0, size * 0.9));
            }
            case MODERN -> {
                Text title = new Text(block.text());
                title.setFont(Font.font(style.headings(), FontWeight.BOLD, size * scale));
                title.setFill(ink);
                column.getChildren().add(keep(new TextFlow(title), TextAlignment.LEFT, top + size * 0.4, size * 0.9));
            }
            case TEXTBOOK -> {
                Region rule = new Region();
                rule.setMinHeight(1);
                rule.setPrefHeight(1);
                rule.setMaxHeight(1);
                rule.setStyle("-fx-background-color: " + web(faint) + ";");
                VBox.setMargin(rule, new Insets(top, 0, size * 0.5, 0));
                column.getChildren().add(rule);
                Text kicker = new Text(("Capítulo " + (index + 1)).toUpperCase(java.util.Locale.ROOT));
                kicker.setFont(Font.font("Roboto Medium", size * 0.62));
                kicker.setFill(accent);
                column.getChildren().add(keep(new TextFlow(kicker), TextAlignment.LEFT, 0, size * 0.9));
                Text red = new Text(number + "  ");
                red.setFont(Font.font("Roboto Medium", size * scale));
                red.setFill(accent);
                Text title = new Text(block.text());
                title.setFont(Font.font("Roboto Medium", size * scale));
                title.setFill(ink);
                column.getChildren().add(keep(new TextFlow(red, title), TextAlignment.LEFT, 0, size * 0.9));
            }
            default -> {
                if (block.level() <= 2) {
                    Text numbered = new Text(number);
                    numbered.setFont(Font.font(style.headings(), FontWeight.BOLD, size * 0.7));
                    numbered.setFill(accent);
                    column.getChildren().add(keep(new TextFlow(numbered), TextAlignment.LEFT, top, 4));
                    top = 0;
                }
                Text title = new Text(block.text());
                title.setFont(Font.font(style.headings(), FontWeight.BOLD, size * scale));
                title.setFill(ink);
                column.getChildren().add(keep(new TextFlow(title), TextAlignment.LEFT, top, size * 0.8));
            }
        }
    }

    /** A heading line: it stays with what follows it, never alone at the foot of a page. */
    private static TextFlow keep(TextFlow flow, TextAlignment alignment, double top, double bottom) {
        flow.setTextAlignment(alignment);
        flow.setPadding(new Insets(top, 0, bottom, 0));
        flow.setLineSpacing(2);
        flow.getStyleClass().add("keep-with-next");
        return flow;
    }

    private static String web(javafx.scene.paint.Color color) {
        return String.format(Locale.ROOT, "rgba(%d,%d,%d,%.2f)", (int) Math.round(color.getRed() * 255),
                (int) Math.round(color.getGreen() * 255), (int) Math.round(color.getBlue() * 255), color.getOpacity());
    }

    @Override
    public void next() {
        if (settings.mode() == ReaderSettings.Mode.SCROLL) {
            scrollBy(0.85);
            return;
        }
        int step = settings.mode() == ReaderSettings.Mode.DOUBLE ? 2 : 1;
        if (page + step < left.pageCount()) {
            page += step;
            show();
        } else if (chapter + 1 < chapters.size()) {
            chapter++;
            page = 0;
            build(0);
        }
    }

    @Override
    public void previous() {
        if (settings.mode() == ReaderSettings.Mode.SCROLL) {
            scrollBy(-0.85);
            return;
        }
        int step = settings.mode() == ReaderSettings.Mode.DOUBLE ? 2 : 1;
        if (page > 0) {
            page = Math.max(0, page - step);
            show();
        } else if (chapter > 0) {
            chapter--;
            build(1);
        }
    }

    private void scrollBy(double screens) {
        double content = scroll.getContent().getLayoutBounds().getHeight();
        double view = scroll.getViewportBounds().getHeight();
        if (content > view) {
            scroll.setVvalue(Math.max(0, Math.min(1, scroll.getVvalue() + screens * view / (content - view))));
        }
    }

    @Override
    public void go(Position position) {
        int target = Math.max(0, Math.min(chapters.size() - 1, position.chapter()));
        double fraction = Math.max(0, Math.min(1, position.fraction()));
        if (settings.mode() != ReaderSettings.Mode.SCROLL && target == builtChapter && settings == builtSettings
                && pending < 0) {
            // The chapter is already set and cut: only the page changes, nothing is set again.
            int count = left.pageCount();
            page = fraction >= 1 ? count - 1 : Math.min(count - 1, (int) Math.floor(fraction * count));
            if (settings.mode() == ReaderSettings.Mode.DOUBLE) {
                page -= page % 2;
            }
            anchor = new Position(target, fraction);
            anchorPage = page;
            show();
            return;
        }
        chapter = target;
        if (settings.mode() == ReaderSettings.Mode.SCROLL) {
            if (target < loadedFrom || target >= loadedFrom + chapterStarts.size()) {
                loadScroll(target);
            }
            scrollWanted = new Position(target, fraction);
            settleScroll();
            if (scrollWanted != null) {
                // Not on screen yet: the scroll lands once it has its size.
                javafx.application.Platform.runLater(this::settleScroll);
            }
            fire();
            return;
        }
        build(fraction);
    }

    /** The chapters in the scroll: from {@link #loadedFrom}, one start mark and one column each. */
    private final VBox scrollBox = new VBox();
    private int loadedFrom;
    /** Where the scroll must land once it is laid out; null when it already shows it. */
    private Position scrollWanted;
    private boolean adjusting;
    private boolean extendQueued;
    /** How many chapters the scroll keeps set at most; the farthest leave as the reading moves on. */
    private static final int SCROLL_KEEP = 4;

    /** Sets only that chapter in the scroll; the ones around it come in as the scroll gets near. */
    private void loadScroll(int index) {
        adjusting = true;
        scrollBox.getChildren().clear();
        chapterStarts.clear();
        loadedFrom = index;
        scrollBox.getChildren().addAll(scrollChapter(index));
        scrollFlowsChanged();
        adjusting = false;
    }

    private List<Node> scrollChapter(int index) {
        Region start = new Region();
        chapterStarts.add(index - loadedFrom, start);
        VBox column = column(index);
        column.setPadding(new Insets(0, 0, 80, 0));
        return List.of(start, column);
    }

    private void scrollFlowsChanged() {
        List<TextFlow> flows = new ArrayList<>();
        scrollBox.getChildren().forEach(node -> {
            if (node instanceof VBox column) {
                flows.addAll(paragraphs(column));
            }
        });
        scrollLayer.setFlows(flows);
        javafx.application.Platform.runLater(this::drawMarks);
    }

    private void layOutScroll() {
        scroll.applyCss();
        scroll.layout();
    }

    private double scrollY() {
        double content = scroll.getContent() == null ? 0 : scroll.getContent().getLayoutBounds().getHeight();
        return scroll.getVvalue() * Math.max(0, content - scroll.getViewportBounds().getHeight());
    }

    private void setScrollY(double y) {
        double content = scroll.getContent().getLayoutBounds().getHeight();
        double view = scroll.getViewportBounds().getHeight();
        scroll.setVvalue(content > view ? Math.max(0, Math.min(1, y / (content - view))) : 0);
    }

    /** Lands on the place asked for, once the scroll has a size, and brings the neighbors in. */
    private void settleScroll() {
        if (scrollWanted == null || settings.mode() != ReaderSettings.Mode.SCROLL) {
            return;
        }
        layOutScroll();
        if (scroll.getViewportBounds().getHeight() <= 0) {
            return;
        }
        Position wanted = scrollWanted;
        scrollWanted = null;
        adjusting = true;
        setScrollY(yOf(wanted.chapter(), wanted.fraction()));
        adjusting = false;
        queueExtend();
    }

    private double yOf(int index, double fraction) {
        int at = Math.max(0, Math.min(chapterStarts.size() - 1, index - loadedFrom));
        double start = chapterStarts.get(at).getBoundsInParent().getMinY();
        return start + (chapterEnd(at) - start) * fraction;
    }

    /** Where the loaded chapter at that place in the list ends, in the scroll's content. */
    private double chapterEnd(int at) {
        return at + 1 < chapterStarts.size() ? chapterStarts.get(at + 1).getBoundsInParent().getMinY()
                : scrollBox.getHeight() - scrollBox.getPadding().getBottom();
    }

    private void queueExtend() {
        if (!extendQueued) {
            extendQueued = true;
            javafx.application.Platform.runLater(() -> {
                extendQueued = false;
                extendScroll();
            });
        }
    }

    /**
     * Near the end of what is set, the next chapter comes in; near the top, the one before, with
     * the scroll moved by its height so the text on screen stays still. One chapter per pass, so
     * the window never stops for long.
     */
    private void extendScroll() {
        if (settings.mode() != ReaderSettings.Mode.SCROLL || chapterStarts.isEmpty() || scrollWanted != null) {
            return;
        }
        double view = scroll.getViewportBounds().getHeight();
        if (view <= 0) {
            return;
        }
        double y = scrollY();
        double content = scroll.getContent().getLayoutBounds().getHeight();
        int loadedTo = loadedFrom + chapterStarts.size() - 1;
        adjusting = true;
        try {
            if (content - (y + view) < view * 2 && loadedTo + 1 < chapters.size()) {
                scrollBox.getChildren().addAll(scrollChapter(loadedTo + 1));
                scrollFlowsChanged();
                layOutScroll();
                setScrollY(y);
                trimScroll(true);
                queueExtend();
            } else if (y < view * 2 && loadedFrom > 0) {
                double before = chapterStarts.getFirst().getBoundsInParent().getMinY();
                loadedFrom--;
                scrollBox.getChildren().addAll(0, scrollChapter(loadedFrom));
                scrollFlowsChanged();
                layOutScroll();
                double added = chapterStarts.get(1).getBoundsInParent().getMinY() - before;
                setScrollY(y + added);
                trimScroll(false);
                queueExtend();
            }
        } finally {
            adjusting = false;
        }
    }

    /** Drops the chapter farthest from the one read when more than {@link #SCROLL_KEEP} are set. */
    private void trimScroll(boolean grewBelow) {
        if (chapterStarts.size() <= SCROLL_KEEP) {
            return;
        }
        if (grewBelow) {
            double y = scrollY();
            double height = chapterStarts.get(1).getBoundsInParent().getMinY()
                    - chapterStarts.getFirst().getBoundsInParent().getMinY();
            scrollBox.getChildren().remove(0, 2);
            chapterStarts.removeFirst();
            loadedFrom++;
            scrollFlowsChanged();
            layOutScroll();
            setScrollY(y - height);
        } else {
            int size = scrollBox.getChildren().size();
            scrollBox.getChildren().remove(size - 2, size);
            chapterStarts.removeLast();
            scrollFlowsChanged();
            layOutScroll();
        }
    }

    private int chapterAtScroll() {
        double y = scrollY() + 1;
        int found = 0;
        for (int i = 0; i < chapterStarts.size(); i++) {
            if (chapterStarts.get(i).getBoundsInParent().getMinY() <= y) {
                found = i;
            }
        }
        return loadedFrom + found;
    }

    /** Sets the chapter in the page windows; the page is chosen once the chapter is cut. */
    private void build(double fraction) {
        pending = fraction;
        builtChapter = chapter;
        builtSettings = settings;
        left.setColumn(column(chapter));
        right.clear();
        if (settings.mode() == ReaderSettings.Mode.DOUBLE) {
            // The page on the right comes a moment later: the left one, where the reading goes on, first.
            int built = ++builds;
            javafx.application.Platform.runLater(() -> {
                if (built == builds && settings.mode() == ReaderSettings.Mode.DOUBLE) {
                    right.setColumn(column(chapter));
                    right.cutLike(left);
                    right.showPage(page + 1);
                    drawMarks();
                }
            });
        }
        left.requestLayout();
    }

    private int builds;

    private void afterCut() {
        if (pending >= 0) {
            int count = left.pageCount();
            page = Math.min(count - 1, (int) Math.floor(pending * count));
            if (pending >= 1) {
                page = count - 1;
            }
            if (settings.mode() == ReaderSettings.Mode.DOUBLE) {
                page -= page % 2;
            }
            anchor = new Position(chapter, pending);
            anchorPage = page;
            pending = -1;
        }
        page = Math.max(0, Math.min(page, left.pageCount() - 1));
        show();
    }

    private void show() {
        left.showPage(page);
        if (settings.mode() == ReaderSettings.Mode.DOUBLE) {
            right.cutLike(left);
            right.showPage(page + 1);
        }
        fire();
    }

    @Override
    public Position position() {
        if (settings.mode() == ReaderSettings.Mode.SCROLL) {
            if (scrollWanted != null) {
                return scrollWanted;
            }
            return new Position(chapter, scrollFraction());
        }
        int count = Math.max(1, left.pageCount());
        if (anchor != null && anchor.chapter() == chapter && anchorPage == page) {
            return anchor;
        }
        return new Position(chapter, (double) page / count);
    }

    private double scrollFraction() {
        int at = chapter - loadedFrom;
        if (at < 0 || at >= chapterStarts.size() || scroll.getContent() == null) {
            return 0;
        }
        double y = scrollY();
        double start = chapterStarts.get(at).getBoundsInParent().getMinY();
        double end = chapterEnd(at);
        return end <= start ? 0 : Math.max(0, Math.min(1, (y - start) / (end - start)));
    }

    @Override
    public double progress() {
        Position at = position();
        double done = at.chapter() + at.fraction();
        if (settings.mode() != ReaderSettings.Mode.SCROLL && page >= left.pageCount() - 1 && chapter == chapters.size() - 1) {
            return 1;
        }
        return Math.max(0, Math.min(1, done / chapters.size()));
    }

    @Override
    public void seek(double progress) {
        double at = Math.max(0, Math.min(0.9999, progress)) * chapters.size();
        go(new Position((int) Math.floor(at), at - Math.floor(at)));
    }

    @Override
    public String where() {
        if (settings.mode() == ReaderSettings.Mode.SCROLL) {
            return "Cap. " + (chapter + 1) + " de " + chapters.size();
        }
        return "Cap. " + (chapter + 1) + " de " + chapters.size() + " · p. " + (page + 1) + " de " + Math.max(1, left.pageCount());
    }

    @Override
    public String left() {
        if (settings.mode() == ReaderSettings.Mode.SCROLL) {
            return Math.round(progress() * 100) + "% do livro";
        }
        int rest = Math.max(0, left.pageCount() - 1 - page - (settings.mode() == ReaderSettings.Mode.DOUBLE ? 1 : 0));
        return rest == 0 ? "Última página do capítulo" : rest + (rest == 1 ? " página" : " páginas") + " até o fim do capítulo";
    }

    @Override
    public String chapterTitle() {
        return chapters.get(chapter).title();
    }

    @Override
    public List<Double> chapterMarks() {
        List<Double> marks = new ArrayList<>();
        for (int i = 1; i < chapters.size(); i++) {
            marks.add((double) i / chapters.size());
        }
        return marks;
    }

    @Override
    public List<Place> contents() {
        List<Place> places = new ArrayList<>();
        for (int i = 0; i < chapters.size(); i++) {
            places.add(new Place(chapters.get(i).title(), String.valueOf(i + 1), new Position(i, 0)));
        }
        return places;
    }

    @Override
    public void find(String text, Consumer<List<Place>> found) {
        String wanted = plain(text);
        List<Place> places = new ArrayList<>();
        if (wanted.isBlank()) {
            found.accept(places);
            return;
        }
        for (int i = 0; i < chapters.size() && places.size() < 100; i++) {
            List<EpubBook.Block> blocks = chapters.get(i).blocks();
            for (int b = 0; b < blocks.size() && places.size() < 100; b++) {
                String body = blocks.get(b).text();
                int at = plain(body).indexOf(wanted);
                if (at >= 0) {
                    int from = Math.max(0, at - 40);
                    int to = Math.min(body.length(), at + wanted.length() + 60);
                    String passage = (from > 0 ? "…" : "") + body.substring(from, to) + (to < body.length() ? "…" : "");
                    places.add(new Place(passage, chapters.get(i).title(), new Position(i, (double) b / blocks.size())));
                }
            }
        }
        found.accept(places);
    }

    @Override
    public int pageCount() {
        return 0;
    }

    @Override
    public int page() {
        return 0;
    }

    @Override
    public void onMove(Runnable listener) {
        listeners.add(listener);
    }

    private void fire() {
        listeners.forEach(Runnable::run);
        javafx.application.Platform.runLater(this::drawMarks);
    }

    private final SelectionLayer scrollLayer = new SelectionLayer();
    private boolean scrollAttached;
    private List<Mark> marks = List.of();

    @Override
    public void setMarks(List<Mark> value) {
        marks = List.copyOf(value);
        drawMarks();
    }

    @Override
    public void onSelect(Consumer<SelectionLayer.Selected> listener) {
        left.layer.onSelect(listener);
        right.layer.onSelect(listener);
        scrollLayer.onSelect(listener);
    }

    /** The underlines of the marks: of the open chapter in pages, of every chapter in the scroll. */
    private void drawMarks() {
        if (settings.mode() == ReaderSettings.Mode.SCROLL) {
            scrollLayer.drawMarks(marks);
        } else {
            List<Mark> here = marks.stream().filter(m -> m.chapter() == chapter).toList();
            left.layer.drawMarks(here);
            right.layer.drawMarks(here);
        }
    }

    /** The paragraphs of a column that can be selected, in order. */
    private static List<TextFlow> paragraphs(VBox column) {
        List<TextFlow> flows = new ArrayList<>();
        for (Node node : column.getChildren()) {
            if (node instanceof TextFlow flow && flow.getProperties().containsKey(SelectionLayer.BLOCK)) {
                flows.add(flow);
            }
        }
        return flows;
    }

    private static String plain(String text) {
        return java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }

    /**
     * A window on a chapter: the column of text moves up behind a clip, one page at a time.
     * The pages end on line boundaries, worked out from the lines of every paragraph.
     */
    private static final class PageWindow extends Pane {

        private VBox column;
        private final List<Double> breaks = new ArrayList<>();
        private int shown;
        private double laidOutWidth = -1;
        private double laidOutHeight = -1;
        private Runnable onCut = () -> {
        };
        private final Rectangle clip = new Rectangle();
        final SelectionLayer layer = new SelectionLayer();

        PageWindow() {
            setClip(clip);
            setMinHeight(200);
            layer.attach(this);
        }

        void onCut(Runnable listener) {
            onCut = listener;
        }

        void setPageWidth(double width) {
            setMinWidth(width);
            setPrefWidth(width);
            setMaxWidth(width);
        }

        void clear() {
            column = null;
            breaks.clear();
            getChildren().clear();
        }

        void setColumn(VBox value) {
            column = value;
            getChildren().setAll(column, layer);
            layer.setFlows(paragraphs(column));
            laidOutWidth = -1;
            requestLayout();
        }

        int pageCount() {
            return Math.max(1, breaks.size() - 1);
        }

        void cutLike(PageWindow other) {
            breaks.clear();
            breaks.addAll(other.breaks);
        }

        void showPage(int index) {
            shown = index;
            if (column == null) {
                return;
            }
            boolean exists = index >= 0 && index + 1 < breaks.size();
            column.setVisible(exists);
            layer.setVisible(exists);
            if (exists) {
                double top = breaks.get(index);
                column.setTranslateY(-top);
                layer.setTranslateY(-top);
                layer.clearSelection();
                clip.setHeight(breaks.get(index + 1) - top);
            }
        }

        /** The window takes the room it is given; the column's height must not push the page. */
        @Override
        protected double computePrefHeight(double width) {
            return 200;
        }

        @Override
        protected void layoutChildren() {
            if (column == null) {
                return;
            }
            double width = getWidth();
            double height = getHeight();
            column.resizeRelocate(0, 0, width, column.prefHeight(width));
            column.layout();
            clip.setWidth(width);
            if (width != laidOutWidth || height != laidOutHeight) {
                laidOutWidth = width;
                laidOutHeight = height;
                cut(height);
                showPage(shown);
                onCut.run();
            }
        }

        /** Each page ends at the last line that fits whole. */
        private void cut(double height) {
            breaks.clear();
            List<Double> lines = new ArrayList<>();
            for (Node child : column.getChildren()) {
                double top = child.getBoundsInParent().getMinY();
                if (child instanceof TextFlow flow) {
                    double lineHeight = lineHeight(flow);
                    double inner = flow.getHeight() - flow.getPadding().getTop() - flow.getPadding().getBottom();
                    int count = Math.max(1, (int) Math.round(inner / lineHeight));
                    double step = inner / count;
                    for (int i = 1; i <= count; i++) {
                        lines.add(top + flow.getPadding().getTop() + step * i);
                    }
                    // A heading keeps its first line with the next one: no heading alone at the foot of a page.
                    if (flow.getStyleClass().contains("keep-with-next")) {
                        lines.removeLast();
                    }
                } else {
                    lines.add(child.getBoundsInParent().getMaxY());
                }
            }
            double end = column.getHeight();
            breaks.add(0.0);
            double page = Math.max(120, height);
            double top = 0;
            // The lines come in order down the column: each page only looks past the last one.
            int next = 0;
            while (top < end - 1) {
                double limit = top + page;
                double best = -1;
                while (next < lines.size() && lines.get(next) <= top + 1) {
                    next++;
                }
                for (int k = next; k < lines.size() && lines.get(k) <= limit + 0.5; k++) {
                    best = lines.get(k);
                }
                if (best < 0) {
                    best = Math.min(end, limit);
                }
                if (limit >= end) {
                    best = end;
                }
                breaks.add(best);
                top = best;
            }
            if (breaks.size() == 1) {
                breaks.add(Math.max(1, end));
            }
        }

        private static double lineHeight(TextFlow flow) {
            for (Node node : flow.getChildren()) {
                if (node instanceof Text text) {
                    Text probe = new Text("Ag");
                    probe.setFont(text.getFont());
                    return probe.getLayoutBounds().getHeight() + flow.getLineSpacing();
                }
            }
            return 20;
        }
    }
}
