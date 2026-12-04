package io.github.luanfrombrazil.secondbrain.note;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Runs the Tectonic program. Never call it from the JavaFX thread. */
public final class TectonicCompiler {

    /** @param line 1-based, or 0 when the log does not say */
    public record Problem(int line, String message) {
    }

    /** @param pdf the produced file; null when the compilation failed */
    public record Result(Path pdf, List<Problem> problems, String log) {
        public boolean succeeded() {
            return pdf != null;
        }
    }

    private static final Pattern TEX_ERROR = Pattern.compile("^! (.*)$");
    private static final Pattern TEX_LINE = Pattern.compile("^l\\.(\\d+) .*$");
    private static final Pattern GENERAL_ERROR = Pattern.compile("^error: (.*)$");
    private static final long TIMEOUT_SECONDS = 600;
    private static final String PROPERTY = "secondbrain.tectonic";
    private static final String EXECUTABLE = System.getProperty("os.name", "").startsWith("Windows") ? "tectonic.exe" : "tectonic";
    private static final Path TOOL_PATH = Path.of("tools", "tectonic", EXECUTABLE);

    private final Path executable;

    public TectonicCompiler(Path executable) {
        this.executable = executable;
    }

    /**
     * Looks, in order: in the system property; in tools/tectonic of the working folder and of
     * every folder above where the program's classes are, which works from Maven, from an IDE
     * and next to an installed program; and finally in the system PATH.
     */
    public static Optional<TectonicCompiler> find() {
        return candidates().stream()
                .filter(Files::isRegularFile)
                .findFirst()
                .map(path -> new TectonicCompiler(path.toAbsolutePath()));
    }

    /** Every place searched, in order, for the error message. */
    public static List<Path> candidates() {
        List<Path> places = new ArrayList<>();
        String configured = System.getProperty(PROPERTY);
        if (configured != null) {
            places.add(Path.of(configured));
        }
        places.add(Path.of("").toAbsolutePath().resolve(TOOL_PATH));
        try {
            Path code = Path.of(TectonicCompiler.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            for (Path folder = code; folder != null; folder = folder.getParent()) {
                places.add(folder.resolve(TOOL_PATH));
            }
        } catch (Exception e) {
            // no code location: the other places still count
        }
        String systemPath = System.getenv("PATH");
        if (systemPath != null) {
            for (String folder : systemPath.split(java.io.File.pathSeparator)) {
                if (!folder.isBlank()) {
                    places.add(Path.of(folder).resolve(EXECUTABLE));
                }
            }
        }
        return places.stream().distinct().toList();
    }

    public Result compile(Path texFile, Path outputFolder) throws IOException, InterruptedException {
        return compile(texFile, Files.readString(texFile, StandardCharsets.UTF_8), outputFolder);
    }

    /**
     * Compiles this text as if it were the note's file. Works on a private copy, because the
     * note may be saved again while the compiler is reading; images and inputs are still
     * found next to the note.
     */
    public Result compile(Path texFile, String content, Path outputFolder) throws IOException, InterruptedException {
        Files.createDirectories(outputFolder);
        String fileName = texFile.getFileName().toString();
        Path copy = outputFolder.resolve(fileName);
        Files.writeString(copy, content, StandardCharsets.UTF_8);
        List<String> command = new java.util.ArrayList<>(List.of(executable.toString(), "-X", "compile", fileName,
                "--synctex", "--outdir", ".", "-Z", "search-path=" + texFile.toAbsolutePath().getParent()));
        // The pictures of the note live in the card's folder, named like the note.
        String stem = fileName.endsWith(".tex") ? fileName.substring(0, fileName.length() - 4) : fileName;
        Path folder = texFile.toAbsolutePath().getParent().resolve(stem);
        if (Files.isDirectory(folder)) {
            command.add("-Z");
            command.add("search-path=" + folder);
        }
        Process process = new ProcessBuilder(command)
                .directory(outputFolder.toAbsolutePath().toFile())
                .redirectErrorStream(true)
                .start();
        StringBuilder log = new StringBuilder();
        Thread reader = Thread.ofVirtual().start(() -> {
            try {
                log.append(new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException e) {
                log.append(e.getMessage());
            }
        });
        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            return new Result(null, List.of(new Problem(0, "A compilação demorou demais.")), log.toString());
        }
        reader.join();
        String output = log.toString();
        String name = texFile.getFileName().toString().replaceFirst("\\.tex$", "") + ".pdf";
        Path pdf = outputFolder.resolve(name);
        if (process.exitValue() != 0 || !Files.exists(pdf)) {
            return new Result(null, parseProblems(output), output);
        }
        // The next compilation may fail with another text; this one is the paper's.
        Files.writeString(textOf(pdf), content, StandardCharsets.UTF_8);
        return new Result(pdf, List.of(), output);
    }

    /** The text a PDF came from, kept beside it: the lines SyncTeX names are of this text. */
    public static Path textOf(Path pdf) {
        return pdf.resolveSibling(pdf.getFileName().toString().replaceFirst("\\.pdf$", "") + ".compiled");
    }

    /** The errors in Tectonic's output: TeX ones with their line first, then the general ones. */
    static List<Problem> parseProblems(String log) {
        List<Problem> withLine = new ArrayList<>();
        List<Problem> general = new ArrayList<>();
        String pending = null;
        for (String line : log.split("\\R")) {
            Matcher tex = TEX_ERROR.matcher(line);
            Matcher position = TEX_LINE.matcher(line);
            Matcher other = GENERAL_ERROR.matcher(line);
            if (tex.matches()) {
                pending = tex.group(1);
            } else if (position.matches() && pending != null) {
                withLine.add(new Problem(Integer.parseInt(position.group(1)), pending));
                pending = null;
            } else if (other.matches()) {
                general.add(new Problem(0, other.group(1)));
            }
        }
        withLine.addAll(general);
        return withLine;
    }
}
