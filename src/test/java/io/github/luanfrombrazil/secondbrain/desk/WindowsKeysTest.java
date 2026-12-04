package io.github.luanfrombrazil.secondbrain.desk;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class WindowsKeysTest {

    /** Only finds the functions of user32: no shortcut is taken and no key is pressed. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void theFunctionsOfWindowsAreFound() {
        assertDoesNotThrow(WindowsKeys::new);
    }
}
