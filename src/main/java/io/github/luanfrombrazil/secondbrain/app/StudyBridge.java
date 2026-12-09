package io.github.luanfrombrazil.secondbrain.app;

import io.github.luanfrombrazil.secondbrain.card.Card;
import io.github.luanfrombrazil.secondbrain.deck.StudyView;
import io.github.luanfrombrazil.secondbrain.flashcard.Cloze;
import io.github.luanfrombrazil.secondbrain.flashcard.Mode;
import io.github.luanfrombrazil.secondbrain.flashcard.Study;
import io.github.luanfrombrazil.secondbrain.flashcard.StudySession;
import io.github.luanfrombrazil.secondbrain.property.FlashcardProperty;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

/** Turns the question of the session into what the study screen shows (5.11). */
final class StudyBridge {

    /** How much of the note the answer shows, when the back is the note. */
    static final int NOTE_LIMIT = 900;

    private StudyBridge() {
    }

    static StudyView.Prompt prompt(Card card, FlashcardProperty flashcard, StudySession session, String note,
                                   Path vaultRoot, Instant now) {
        Study.Entry entry = session.current();
        String key = entry.item().key();
        List<String> keys = flashcard.keys();
        String detail = flashcard.mode().label();
        if (keys.size() > 1) {
            String unit = flashcard.mode() == Mode.IMAGE_OCCLUSION ? "área" : "item";
            detail += " · " + unit + " " + (keys.indexOf(key) + 1) + " de " + keys.size();
        }
        String progress = session.position() + " de " + session.total() + " hoje";
        String front = flashcard.front().isBlank() ? card.title() : flashcard.front().strip();
        String back = flashcard.back().isBlank() ? noteText(note) : flashcard.back().strip();
        List<StudyView.Piece> question = List.of();
        List<StudyView.Piece> answer = List.of();
        StudyView.Picture picture = null;
        String expected = null;
        switch (flashcard.mode()) {
            case BASIC -> {
                question = plain(front);
                answer = plain(back);
            }
            case BOTH_WAYS -> {
                boolean reverse = "back".equals(key);
                question = plain(reverse ? back : front);
                answer = plain(reverse ? front : back);
            }
            case TYPE_ANSWER -> {
                question = plain(front);
                expected = back;
            }
            case CLOZE -> {
                int n = Integer.parseInt(key.substring(1));
                question = pieces(Cloze.question(flashcard.cloze(), n));
                answer = pieces(Cloze.answer(flashcard.cloze(), n));
            }
            case IMAGE_OCCLUSION -> {
                int asked = Integer.parseInt(key.substring(1));
                List<StudyView.Area> areas = flashcard.areas().stream()
                        .map(a -> new StudyView.Area(a.x(), a.y(), a.width(), a.height())).toList();
                if (flashcard.image() != null) {
                    picture = new StudyView.Picture(vaultRoot.resolve(flashcard.image()).toUri().toString(), areas, asked);
                }
                question = flashcard.front().isBlank() ? List.of() : plain(flashcard.front().strip());
            }
        }
        return new StudyView.Prompt(card.title(), detail, progress, question, answer, picture, expected,
                session.waits(now));
    }

    private static List<StudyView.Piece> plain(String text) {
        return text == null || text.isBlank() ? List.of() : List.of(new StudyView.Piece(text, false));
    }

    private static List<StudyView.Piece> pieces(List<Cloze.Piece> pieces) {
        return pieces.stream().map(p -> new StudyView.Piece(p.text(), p.marked())).toList();
    }

    /** The note as the answer shows it: without the frontmatter, cut at a limit. */
    static String noteText(String note) {
        if (note == null) {
            return "";
        }
        String text = note.strip();
        if (text.startsWith("---")) {
            int end = text.indexOf("\n---", 3);
            if (end >= 0) {
                text = text.substring(end + 4).strip();
            }
        }
        return text.length() > NOTE_LIMIT ? text.substring(0, NOTE_LIMIT).strip() + "…" : text;
    }
}
