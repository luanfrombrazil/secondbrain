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

    private static final String LONG = "Você está numa agência dos correios para enviar um presente, um pacote repleto de taças de "
            + "champanhe, a um primo que mora na Sibéria, e estampa nele a palavra frágil, em letras vermelhas e garrafais.";

    private static List<String> outline(List<EpubBook.Block> blocks) {
        return blocks.stream().map(b -> b.role() + " " + b.label() + "|" + b.title()).toList();
    }

    @Test
    void titlesMarkedOnlyWithAClassAreFound() throws IOException {
        // As in many books converted from others: the names and the styles of the classes are all there is.
        assertEquals(List.of("CHAPTER 1|Entre Dâmocles e Hidra", "SUMMARY |Cortem minha cabeça — Como malhar em Dubai",
                        "SECTION |METADE DA VIDA", "BODY |" + LONG, "SUBSECTION |Sobre nomear", "BODY |" + LONG),
                outline(EpubBook.blocks("<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><style>.big { font-size: 1.8em } "
                        + ".it { font-style: italic }</style></head><body><div class=\"box\"><p class=\"big\">1. Entre Dâmocles e Hidra</p>"
                        + "<p class=\"it\">Cortem minha cabeça — Como malhar em Dubai</p><p class=\"heading_s1\">METADE DA VIDA</p>"
                        + "<p class=\"txt\">" + LONG + "</p><p class=\"heading_s3 it\">Sobre nomear</p><p class=\"txt\">" + LONG
                        + "</p></div></body></html>")));
    }

    @Test
    void epubTypesNameThePartsOfAChapter() throws IOException {
        assertEquals(List.of("KICKER |Capítulo 3", "CHAPTER |A regra da cadeia", "SECTION |Uma introdução",
                        "EPIGRAPH |Tudo muda.", "BODY |" + LONG),
                outline(EpubBook.blocks("<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\"><body>"
                        + "<section epub:type=\"chapter\"><p>Capítulo 3</p><p epub:type=\"title\">A regra da cadeia</p>"
                        + "<p role=\"doc-subtitle\">Uma introdução</p><blockquote epub:type=\"epigraph\"><p>Tudo muda.</p></blockquote>"
                        + "<p>" + LONG + "</p></section></body></html>")));
    }

    @Test
    void withNoMarkAtAllTheTableOfContentsTells() throws IOException {
        assertEquals(List.of("CHAPTER |O gato e a máquina", "BODY |" + LONG, "BODY |Uma frase curta", "SECTION |Os estressores",
                        "BODY |" + LONG),
                outline(EpubBook.blocks("<html xmlns=\"http://www.w3.org/1999/xhtml\"><body><p>O gato e a máquina</p><p>" + LONG
                                + "</p><p>Uma frase curta</p><p>Os estressores</p><p>" + LONG + "</p></body></html>",
                        new EpubStructure.Label("O Gato e a Máquina", 1), new EpubStructure.Label("Os estressores", 2))));
    }

    @Test
    void aPartKeepsItsNameApartFromItsTitle() throws IOException {
        assertEquals(List.of("PART Livro I|O antifrágil: uma introdução", "BODY |" + LONG),
                outline(blocks("<h1><span>Livro I<br/></span>O antifrágil: uma introdução</h1><p>" + LONG + "</p>")));
    }

    @Test
    void ordinaryTextStaysText() throws IOException {
        assertEquals(List.of("BODY |" + LONG, "BODY |Como?", "BODY |— Não sei.", "BODY |Três itens", "BODY |1984 foi um bom ano."),
                outline(blocks("<p>" + LONG + "</p><p>Como?</p><p>— Não sei.</p><ul><li>Três itens</li></ul><p>1984 foi um bom ano.</p>")));
    }
}
