package io.github.luanfrombrazil.secondbrain.flashcard;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The text of a cloze: {{c1::resposta}} or {{c1::resposta::dica}}; each number is a question. */
public final class Cloze {

    private static final Pattern GAP = Pattern.compile("\\{\\{c(\\d+)::(.*?)(?:::(.*?))?}}", Pattern.DOTALL);

    /** A piece of the shown text; marked when it is the asked gap. */
    public record Piece(String text, boolean marked) {
    }

    private Cloze() {
    }

    /** The numbers of the gaps, in order, each once. */
    public static List<Integer> numbers(String text) {
        TreeSet<Integer> found = new TreeSet<>();
        if (text != null) {
            Matcher matcher = GAP.matcher(text);
            while (matcher.find()) {
                found.add(Integer.parseInt(matcher.group(1)));
            }
        }
        return List.copyOf(found);
    }

    /** The question of gap n: its gaps as [...] (or [dica]), the other gaps with their answers. */
    public static List<Piece> question(String text, int n) {
        return pieces(text, n, false);
    }

    /** The answer of gap n: every gap with its answer, gap n marked. */
    public static List<Piece> answer(String text, int n) {
        return pieces(text, n, true);
    }

    /** The pieces as one plain text. */
    public static String plain(List<Piece> pieces) {
        StringBuilder text = new StringBuilder();
        pieces.forEach(p -> text.append(p.text()));
        return text.toString();
    }

    private static List<Piece> pieces(String text, int n, boolean answered) {
        List<Piece> pieces = new ArrayList<>();
        if (text == null) {
            return pieces;
        }
        Matcher matcher = GAP.matcher(text);
        int at = 0;
        while (matcher.find()) {
            if (matcher.start() > at) {
                pieces.add(new Piece(text.substring(at, matcher.start()), false));
            }
            boolean asked = Integer.parseInt(matcher.group(1)) == n;
            if (asked && !answered) {
                pieces.add(new Piece("[" + (matcher.group(3) != null ? matcher.group(3) : "...") + "]", true));
            } else {
                pieces.add(new Piece(matcher.group(2), asked));
            }
            at = matcher.end();
        }
        if (at < text.length()) {
            pieces.add(new Piece(text.substring(at), false));
        }
        return pieces;
    }
}
