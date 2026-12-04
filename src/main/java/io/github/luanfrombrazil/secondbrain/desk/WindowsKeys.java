package io.github.luanfrombrazil.secondbrain.desk;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/**
 * Ctrl Alt Espaço in any program of Windows, through user32 itself. The shortcut belongs to the thread
 * that asks for it, which then waits for it.
 */
public final class WindowsKeys implements AutoCloseable {

    private static final int ALT = 1;
    private static final int CONTROL = 2;
    private static final int NO_REPEAT = 0x4000;
    private static final int SPACE = 0x20;
    private static final int KEY_CONTROL = 0x11;
    private static final int KEY_ALT = 0x12;
    private static final int KEY_INSERT = 0x2D;
    private static final int KEY_UP = 2;
    private static final int EXTENDED = 1;
    private static final int WM_HOTKEY = 0x0312;
    private static final int WM_QUIT = 0x0012;
    /** Where a MSG holds its message, after the window's handle. */
    private static final long MESSAGE_OFFSET = 8;
    private static final long MESSAGE_SIZE = 48;

    private final MethodHandle registerHotKey;
    private final MethodHandle getMessage;
    private final MethodHandle postThreadMessage;
    private final MethodHandle keyState;
    private final MethodHandle keyEvent;
    private final MethodHandle clipboardSequence;
    private final MethodHandle currentThread;
    private volatile int threadId;

    WindowsKeys() {
        Linker linker = Linker.nativeLinker();
        SymbolLookup user = SymbolLookup.libraryLookup("user32", Arena.global());
        SymbolLookup kernel = SymbolLookup.libraryLookup("kernel32", Arena.global());
        registerHotKey = linker.downcallHandle(user.findOrThrow("RegisterHotKey"), FunctionDescriptor.of(ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
        getMessage = linker.downcallHandle(user.findOrThrow("GetMessageW"), FunctionDescriptor.of(ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
        postThreadMessage = linker.downcallHandle(user.findOrThrow("PostThreadMessageW"), FunctionDescriptor.of(
                ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));
        keyState = linker.downcallHandle(user.findOrThrow("GetAsyncKeyState"),
                FunctionDescriptor.of(ValueLayout.JAVA_SHORT, ValueLayout.JAVA_INT));
        keyEvent = linker.downcallHandle(user.findOrThrow("keybd_event"), FunctionDescriptor.ofVoid(
                ValueLayout.JAVA_BYTE, ValueLayout.JAVA_BYTE, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
        clipboardSequence = linker.downcallHandle(user.findOrThrow("GetClipboardSequenceNumber"),
                FunctionDescriptor.of(ValueLayout.JAVA_INT));
        currentThread = linker.downcallHandle(kernel.findOrThrow("GetCurrentThreadId"),
                FunctionDescriptor.of(ValueLayout.JAVA_INT));
    }

    /** Null outside Windows. The action runs on the thread of the shortcut. */
    public static WindowsKeys listen(java.util.function.Consumer<WindowsKeys> action) {
        if (!System.getProperty("os.name").startsWith("Windows")) {
            return null;
        }
        WindowsKeys keys = new WindowsKeys();
        Thread thread = new Thread(() -> keys.loop(action), "shortcut");
        thread.setDaemon(true);
        thread.start();
        return keys;
    }

    private void loop(java.util.function.Consumer<WindowsKeys> action) {
        try (Arena arena = Arena.ofConfined()) {
            threadId = (int) currentThread.invokeExact();
            int registered = (int) registerHotKey.invokeExact(MemorySegment.NULL, 1, CONTROL | ALT | NO_REPEAT, SPACE);
            if (registered == 0) {
                System.err.println("Ctrl Alt Espaço is taken by another program");
                return;
            }
            MemorySegment message = arena.allocate(MESSAGE_SIZE, 8);
            while ((int) getMessage.invokeExact(message, MemorySegment.NULL, 0, 0) > 0) {
                if (message.get(ValueLayout.JAVA_INT, MESSAGE_OFFSET) == WM_HOTKEY) {
                    action.accept(this);
                }
            }
        } catch (Throwable e) {
            System.err.println("Shortcut: " + e);
        }
    }

    /**
     * Copies what is selected in the program being used, with Ctrl Insert: in a terminal, Ctrl C would
     * stop what is running. Returns whether anything was copied.
     */
    public boolean copySelection() {
        try {
            for (int i = 0; i < 50 && (held(KEY_CONTROL) || held(KEY_ALT) || held(SPACE)); i++) {
                Thread.sleep(20);
            }
            int before = (int) clipboardSequence.invokeExact();
            press(KEY_CONTROL, 0);
            press(KEY_INSERT, EXTENDED);
            press(KEY_INSERT, EXTENDED | KEY_UP);
            press(KEY_CONTROL, KEY_UP);
            for (int i = 0; i < 15; i++) {
                Thread.sleep(20);
                if ((int) clipboardSequence.invokeExact() != before) {
                    // The program may still be writing the other formats.
                    Thread.sleep(40);
                    return true;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Throwable e) {
            System.err.println("Shortcut: " + e);
        }
        return false;
    }

    private boolean held(int key) throws Throwable {
        return (short) keyState.invokeExact(key) < 0;
    }

    private void press(int key, int flags) throws Throwable {
        keyEvent.invokeExact((byte) key, (byte) 0, flags, 0L);
    }

    @Override
    public void close() {
        try {
            int ignored = (int) postThreadMessage.invokeExact(threadId, WM_QUIT, 0L, 0L);
        } catch (Throwable e) {
            System.err.println("Shortcut: " + e);
        }
    }
}
