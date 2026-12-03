package io.github.luanfrombrazil.secondbrain.reader;

import io.github.luanfrombrazil.secondbrain.reader.Pages.Mark;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MarksDrawerTest {

    @Test
    void aSelectionOverManyParagraphsIsOneMark() {
        String text = "fim do primeiro\n\no segundo";
        Mark first = new Mark(0, 4, 30, 45, "#F2D16B", null, text);
        Mark second = new Mark(0, 5, 0, 9, "#F2D16B", null, text);
        assertEquals(List.of(List.of(first, second)), MarksDrawer.groups(List.of(first, second)));
    }

    @Test
    void theSameWordMarkedTwiceIsTwoMarks() {
        Mark first = new Mark(0, 4, 0, 4, "#F2D16B", null, "caos");
        Mark second = new Mark(0, 9, 7, 11, "#F2D16B", null, "caos");
        assertEquals(List.of(List.of(first), List.of(second)), MarksDrawer.groups(List.of(first, second)));
    }
}
