package io.github.luanfrombrazil.secondbrain.reader;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EpubBookTest {

    private static List<EpubBook.Block> blocks(String body) throws IOException {
        return EpubBook.blocks("<html xmlns=\"http://www.w3.org/1999/xhtml\"><body>" + body + "</body></html>");
    }

    @Test
    void inlineElementsInsideADivStayInOneParagraph() throws IOException {
        assertEquals(List.of(new EpubBook.Block(0,
                        "O fragilista acredita no delírio soviético de Harvard, a superestimação do que se sabe.")),
                blocks("<div class=\"txt\">O fragilista acredita no <a href=\"#n1\">delírio</a> "
                        + "<span class=\"i\">soviético de Harvard</span>, a superestimação do que se sabe.</div>"));
    }

    @Test
    void aParagraphWithABlockInsideIsSplitOnlyWhereTheBlockIs() throws IOException {
        assertEquals(List.of(new EpubBook.Block(0, "O que ele não vê, e por quê."),
                        new EpubBook.Block(0, "Um bloco no meio."),
                        new EpubBook.Block(0, "O resto da frase.")),
                blocks("<p>O que <i>ele</i> não vê, e <em>por quê</em>.<div>Um bloco no meio.</div>O resto da frase.</p>"));
    }

    @Test
    void headingsParagraphsAndTwoBreaksStartNewBlocks() throws IOException {
        assertEquals(List.of(new EpubBook.Block(1, "Capítulo 1"),
                        new EpubBook.Block(0, "Primeira linha segunda linha"),
                        new EpubBook.Block(0, "Depois de duas quebras"),
                        new EpubBook.Block(0, "Outro parágrafo")),
                blocks("<h1>Capítulo <span>1</span></h1><div>Primeira linha<br/>segunda linha<br/><br/>Depois de duas quebras"
                        + "<p>Outro <b>parágrafo</b></p></div>"));
    }
}
