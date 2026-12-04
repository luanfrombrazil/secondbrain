package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.bibliography.BibFile;
import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.graph.Graph;
import io.github.luanfrombrazil.secondbrain.graph.view.GraphView;
import io.github.luanfrombrazil.secondbrain.note.ComposePanel;
import io.github.luanfrombrazil.secondbrain.note.ComposedDocument;
import io.github.luanfrombrazil.secondbrain.note.NoteDocument;
import io.github.luanfrombrazil.secondbrain.note.SyncTex;
import io.github.luanfrombrazil.secondbrain.note.TectonicCompiler;
import io.github.luanfrombrazil.secondbrain.track.Track;
import io.github.luanfrombrazil.secondbrain.vault.Slug;
import io.github.luanfrombrazil.secondbrain.vault.Vault;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.layout.StackPane;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Compor documento (5.4): the cards are picked in the graph, in order, and their notes become one PDF.
 * Nothing of it stays in the vault (D-25): the files live in a temporary folder.
 */
final class Composer {

    /** What the composer asks of the screen it is in. */
    interface Host {

        /** Shows the document beside the graph. */
        void show(Path pdf, io.github.luanfrombrazil.secondbrain.note.PdfView.PointHandler point);

        /** A double click on the document: the note it came from, at that line. */
        void openNote(Card card, int line);

        /** The graph is free again. */
        void ended();
    }

    private final Vault vault;
    private final GraphView graph;
    private final StackPane area;
    private final BibliographyBridge bibliography;
    private final Host host;
    private final List<String> picked = new ArrayList<>();
    private Track track;
    private List<Card> level = List.of();
    private ComposePanel panel;
    private Path folder;

    Composer(Vault vault, GraphView graph, StackPane area, BibliographyBridge bibliography, Host host) {
        this.vault = vault;
        this.graph = graph;
        this.area = area;
        this.bibliography = bibliography;
        this.host = host;
    }

    boolean active() {
        return panel != null;
    }

    /** @param selected the cards already selected in the graph, which come in the order of their connections */
    void start(Track track, List<Card> level, String title, Collection<String> selected) {
        stop();
        this.track = track;
        this.level = List.copyOf(level);
        panel = new ComposePanel(new ComposePanel.Host() {
            @Override
            public void reordered(List<String> ids) {
                picked.clear();
                picked.addAll(ids);
                refresh();
            }

            @Override
            public void generate() {
                Composer.this.generate();
            }

            @Override
            public void close() {
                stop();
            }
        });
        panel.setTitle(title);
        StackPane.setAlignment(panel, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(panel, new Insets(0, 20, 24, 0));
        area.getChildren().add(panel);
        Graph connections = graph.graph();
        selected.stream().filter(id -> card(id).isPresent())
                .sorted(Comparator.comparingInt(connections::layer)).forEach(picked::add);
        graph.pickCards(this::pick);
        refresh();
    }

    void stop() {
        if (panel == null) {
            return;
        }
        area.getChildren().remove(panel);
        panel = null;
        picked.clear();
        graph.pickCards(null);
        host.ended();
    }

    /** Forgets the last document. */
    void close() {
        deleteFolder(folder);
        folder = null;
    }

    private Optional<Card> card(String id) {
        return level.stream().filter(c -> c.id().equals(id)).findFirst();
    }

    /**
     * A card connected to the ones picked brings the cards in between; one picked already leaves the
     * document.
     */
    private void pick(String id) {
        if (card(id).isEmpty()) {
            return;
        }
        if (!picked.remove(id)) {
            List<String> after = picked.isEmpty() ? List.of() : graph.graph().path(picked.getLast(), id);
            List<String> before = picked.isEmpty() || !after.isEmpty() ? List.of() : graph.graph().path(id, picked.getFirst());
            int at = before.isEmpty() ? picked.size() : 0;
            for (String next : !after.isEmpty() ? after : !before.isEmpty() ? before : List.of(id)) {
                if (!picked.contains(next) && card(next).isPresent()) {
                    picked.add(at++, next);
                }
            }
        }
        refresh();
    }

    private void refresh() {
        panel.show(picked.stream().flatMap(id -> card(id).stream())
                .map(card -> new ComposePanel.Item(card.id(), card.title())).toList());
        panel.setStatus("", false);
        graph.showPicked(picked);
        fade();
    }

    /** Only the cards of the document keep their color; before the first one, all do. */
    void fade() {
        graph.setFaded(picked.isEmpty() ? Set.of()
                : graph.graph().nodes().stream().map(n -> n.id()).filter(id -> !picked.contains(id)).collect(Collectors.toSet()));
    }

    private void generate() {
        Optional<TectonicCompiler> compiler = TectonicCompiler.find();
        if (compiler.isEmpty()) {
            panel.setStatus("O Tectonic não foi encontrado.", false);
            return;
        }
        ComposePanel shown = panel;
        List<ComposedDocument.Part> parts = new ArrayList<>();
        Map<String, Card> cards = new java.util.HashMap<>();
        picked.forEach(id -> card(id).ifPresent(card -> collect(card, 0, parts, cards)));
        String title = panel.title().isBlank() ? track.name() : panel.title();
        ComposedDocument.Options options = panel.options();
        Path old = folder;
        try {
            folder = Files.createTempDirectory("secondbrain-");
            Set<String> cited = new HashSet<>();
            parts.forEach(part -> cited.addAll(NoteDocument.cited(part.source())));
            BibFile bib = bibliography.write(track, cited);
            ComposedDocument document = new ComposedDocument(track.preamble(), title, parts, options, folder,
                    (keys, prefix) -> BibliographyBridge.list(bib, keys, prefix));
            bibliography.prepare(track, document.text(), folder);
            Path tex = folder.resolve(Slug.of(title) + ".tex");
            shown.setStatus("Compilando…", true);
            Path out = folder;
            Thread.ofVirtual().start(() -> {
                TectonicCompiler.Result result;
                try {
                    result = compiler.get().compile(tex, document.text(), out);
                } catch (IOException | InterruptedException e) {
                    result = new TectonicCompiler.Result(null, List.of(new TectonicCompiler.Problem(0, e.getMessage())), "");
                }
                TectonicCompiler.Result finished = result;
                Platform.runLater(() -> {
                    finish(shown, finished, document, cards);
                    deleteFolder(old);
                });
            });
        } catch (IOException e) {
            shown.setStatus("Erro: " + e.getMessage(), false);
        }
    }

    private void collect(Card card, int depth, List<ComposedDocument.Part> parts, Map<String, Card> cards) {
        Path note = vault.notePath(card);
        String source;
        try {
            source = NoteDocument.source(Files.readString(note));
        } catch (IOException noNote) {
            source = NoteDocument.EMPTY_SOURCE;
        }
        parts.add(new ComposedDocument.Part(card.id(), card.title(), source, note, depth));
        cards.put(card.id(), card);
        if (panel.includesInner()) {
            card.innerCards().forEach(inner -> collect(inner, depth + 1, parts, cards));
        }
    }

    private void finish(ComposePanel shown, TectonicCompiler.Result result, ComposedDocument document, Map<String, Card> cards) {
        if (!result.succeeded()) {
            shown.setStatus(problem(result, document, cards), false);
            return;
        }
        shown.setStatus("", false);
        Function<SyncTex.Source, ComposedDocument.Place> place = source -> document.place(source.line());
        SyncTex map = SyncTex.beside(result.pdf()).orElse(null);
        host.show(result.pdf(), (page, x, y) -> Optional.ofNullable(map).flatMap(m -> m.source(page, x, y)).map(place)
                .ifPresent(at -> host.openNote(cards.get(at.id()), at.line())));
    }

    /** The problem, with the note and the line it is in. */
    private static String problem(TectonicCompiler.Result result, ComposedDocument document, Map<String, Card> cards) {
        if (result.problems().isEmpty()) {
            return "Erro na compilação.";
        }
        TectonicCompiler.Problem first = result.problems().getFirst();
        ComposedDocument.Place place = document.place(first.line());
        return (place == null ? "Erro: " : cards.get(place.id()).title() + ", linha " + place.line() + ": ") + first.message();
    }

    private static void deleteFolder(Path folder) {
        if (folder == null) {
            return;
        }
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        } catch (IOException | java.io.UncheckedIOException inUse) {
            // a temporary folder: the system clears it
        }
    }
}
