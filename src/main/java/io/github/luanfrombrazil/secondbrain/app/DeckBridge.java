package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.deck.DeckView;
import io.github.luanfrombrazil.secondbrain.flashcard.Phase;
import io.github.luanfrombrazil.secondbrain.flashcard.Phases;
import io.github.luanfrombrazil.secondbrain.flashcard.ReviewItem;
import io.github.luanfrombrazil.secondbrain.flashcard.Scheduler;
import io.github.luanfrombrazil.secondbrain.flashcard.Study;
import io.github.luanfrombrazil.secondbrain.property.FlashcardProperty;
import io.github.luanfrombrazil.secondbrain.track.Track;
import javafx.scene.paint.Color;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Turns the cards of the open level into the Baralho (5.11): only those with a flashcard. */
final class DeckBridge {

    private DeckBridge() {
    }

    /** The cards with a flashcard, as the session takes them. */
    static List<Study.Source> sources(List<Card> cards) {
        List<Study.Source> sources = new ArrayList<>();
        for (Card card : cards) {
            card.property(FlashcardProperty.class).ifPresent(f -> sources.add(new Study.Source(card.id(), f)));
        }
        return sources;
    }

    static DeckView.Board build(Track track, List<Card> cards, Instant now, ZoneId zone, int newLimit, int reviewLimit) {
        LocalDate today = now.atZone(zone).toLocalDate();
        Study.Today counts = Study.today(Study.queue(sources(cards), now, today, newLimit, reviewLimit));
        Map<Phase, List<DeckView.Item>> columns = new EnumMap<>(Phase.class);
        for (Phase phase : Phase.values()) {
            columns.put(phase, new ArrayList<>());
        }
        for (Card card : cards) {
            FlashcardProperty flashcard = card.property(FlashcardProperty.class).orElse(null);
            if (flashcard == null) {
                continue;
            }
            ReviewItem first = flashcard.first(now);
            Phase phase = first == null ? Phase.NEW : first.phase();
            columns.get(phase).add(new DeckView.Item(card.id(), card.title(), TrackGraphBridge.color(track, card),
                    mode(flashcard), due(first, now, today, zone)));
        }
        List<DeckView.Column> shown = new ArrayList<>();
        for (Phase phase : Phase.values()) {
            List<DeckView.Item> items = columns.get(phase);
            shown.add(new DeckView.Column(phase.label(), Color.web(Phases.color(phase)), items.size(), items));
        }
        return new DeckView.Board(counts.fresh(), counts.learning(), counts.review(), shown);
    }

    /** "Frente e verso", "Cloze · 3 itens", "Oclusão · 4 áreas". */
    static String mode(FlashcardProperty flashcard) {
        int count = flashcard.keys().size();
        return switch (flashcard.mode()) {
            case CLOZE -> "Cloze · " + count + (count == 1 ? " item" : " itens");
            case IMAGE_OCCLUSION -> "Oclusão · " + count + (count == 1 ? " área" : " áreas");
            default -> flashcard.mode().label();
        };
    }

    /** "Nova", "agora", "em 10 min", "hoje", "em 3 dias". */
    static String due(ReviewItem item, Instant now, LocalDate today, ZoneId zone) {
        if (item == null || item.phase() == Phase.NEW || item.due() == null) {
            return "Nova";
        }
        if (!item.due().isAfter(now)) {
            return "agora";
        }
        if (item.phase() != Phase.REVIEW) {
            return "em " + Scheduler.describe(Duration.between(now, item.due()));
        }
        LocalDate day = item.due().atZone(zone).toLocalDate();
        long days = java.time.temporal.ChronoUnit.DAYS.between(today, day);
        return days == 0 ? "hoje" : days == 1 ? "amanhã" : "em " + days + " dias";
    }
}
