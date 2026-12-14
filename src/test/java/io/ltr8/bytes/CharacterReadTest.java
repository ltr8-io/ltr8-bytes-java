package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Main code reads a character through {@link Rfc4648#charAt} alone. The sources are read, since no answer shows it:
 * a {@code charAt} on the sequence itself is right, and several times slower where a program passes other sequences than
 * a {@code String}.
 */
class CharacterReadTest {

    private static final Pattern DIRECT = Pattern.compile("(?<!Rfc4648)\\.charAt\\(|::charAt"
            + "|\\.(chars|codePoints)\\(\\)|Character\\.codePoint(At|Before)\\(");

    @Test
    void everyCharacterIsReadThroughTheScanner() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path source : files.filter(file -> file.toString().endsWith(".java")).sorted().toList()) {
                for (String line : Files.readAllLines(source)) {
                    if (DIRECT.matcher(line).find() && !line.strip().startsWith("*")) {
                        found.add(source.getFileName() + ": " + line.strip());
                    }
                }
            }
        }
        assertEquals(List.of(
                "Rfc4648.java: return text instanceof String string ? string.charAt(i) : text.charAt(i);"), found);
    }
}
