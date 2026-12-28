package io.ltr8.vectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The reader's check of the README's table of capabilities against the cases it marks, judged by planted tables: a
 * count that differs either way, a row missing and a capability of an answer without a row each give a fault, and the
 * table that agrees none.
 */
class HubSuiteCapabilitiesTest {

    private static final String TABLE = """
            # The cases

            ## The capabilities

            | Capability | Cases | A port lacks it where |
            |---|---:|---|
            | `octets` | 859 | its reads take a string |
            | `write_options` | 508 | its write takes no options |
            | `write_reasons` | 252 | its write's refusal carries no constraint as data |
            | `count` | 1,932 | its refusal for a length carries no count |

            ## After
            """;

    private static final Map<String, Integer> MARKED = Map.of("octets", 859, "write_options", 508, "write_reasons", 252,
            "count", 1932);

    private static Path readme(Path dir, String text) throws IOException {
        Files.writeString(dir.resolve("README.md"), text, StandardCharsets.UTF_8);
        return dir;
    }

    private static Map<String, Integer> with(String name, int count) {
        Map<String, Integer> marked = new java.util.HashMap<>(MARKED);
        marked.put(name, count);
        return marked;
    }

    @Test
    void eachDifferenceOfTheTableAndTheMarksIsAFault(@TempDir Path dir) throws IOException {
        Path cases = readme(dir, TABLE);
        assertEquals(List.of(), HubSuite.capabilities(cases, MARKED));
        assertFalse(HubSuite.capabilities(cases, with("octets", 858)).isEmpty(), "a count the reader marks fewer of");
        assertFalse(HubSuite.capabilities(cases, with("count", 1933)).isEmpty(), "a count the reader marks more of");
        assertFalse(HubSuite.capabilities(cases, with("lone_surrogates", 4)).isEmpty(), "a mark with no row");
        assertFalse(HubSuite.capabilities(readme(dir, TABLE.replace("| `octets` | 859 | its reads take a string |\n",
                "")), MARKED).isEmpty(), "a row dropped");
        Map<String, Integer> uncounted = new java.util.HashMap<>(MARKED);
        uncounted.remove("count");
        assertFalse(HubSuite.capabilities(readme(dir, TABLE.replace(
                "| `count` | 1,932 | its refusal for a length carries no count |\n", "")), uncounted).isEmpty(),
                "an answer's capability with no row");
        assertFalse(HubSuite.capabilities(readme(dir, "# The cases\n"), MARKED).isEmpty(), "no section");
    }
}
