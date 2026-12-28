package io.ltr8.vectors;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opentest4j.AssertionFailedError;

/**
 * The suite's entry point over a planted suite: that it calls each check of the whole suite, and not only that each
 * check, called alone, holds.
 */
class HubSuiteEntryTest {

    private static final Map<String, HubSuite.Format> FORMATS = Map.of("base64", new HubSuite.Format(
            Set.of("max_length"), Map.of("CHARACTER", true), HubSuite.LENGTHS, Set.of("max_length"))
            .writer(Set.of(), Set.of()));

    private static Path suite(Path dir, int octets, int version) throws IOException {
        Files.writeString(dir.resolve("README.md"), """
                # A planted suite

                The cases are written to version %d of the case format.

                <!-- common: begin -->
                <!-- common: end -->

                ## The capabilities

                | Capability | Cases | What |
                |---|---|---|
                | `octets` | %d | its read takes no octets |
                | `write_reasons` | 0 | its write's refusal carries no constraint |
                | `count` | 0 | its length refusal carries no count |
                """.formatted(version, octets), StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("fam.json"), "{\"family\": \"fam\", \"about\": \"A test.\", \"cases\": [\n"
                + "{\"id\": \"fam.1\", \"format\": \"base64\", \"octets\": \"54ff\", \"refused\": {\"reason\":"
                + " \"CHARACTER\", \"index\": 1}}\n]}\n", StandardCharsets.US_ASCII);
        return dir;
    }

    private static Throwable run(Path cases) throws Throwable {
        return run(cases, Set.of(), new HubSuite.Counts(1, Map.of()));
    }

    /** Runs every test the entry point makes, in order, and answers the last's failure, or null. */
    private static Throwable run(Path cases, Set<String> lacks, HubSuite.Counts counts) throws Throwable {
        List<DynamicTest> tests = HubSuite.tests(cases, "planted", FORMATS, c -> List.of(), lacks, counts,
                c -> List.of());
        for (DynamicTest test : tests.subList(0, tests.size() - 1)) {
            test.getExecutable().execute();
        }
        try {
            tests.get(tests.size() - 1).getExecutable().execute();
            return null;
        } catch (AssertionFailedError e) {
            return e;
        }
    }

    private static void fails(Throwable failure, String says) {
        assertTrue(failure != null && failure.getMessage().contains(says), String.valueOf(failure));
    }

    @Test
    void theEntryPointHoldsTheReadmesCapabilitiesToTheMarks(@TempDir Path dir) throws Throwable {
        assertNull(run(suite(dir, 1, 3)));
        fails(run(suite(dir, 5, 3)), "the README's capabilities say octets marks 5 cases");
        fails(run(suite(dir, 0, 3)), "the README's capabilities say octets marks 0 cases");
    }

    /** The entry point holds the cases run to the figure at the pin, and a declaration to a case it marks. */
    @Test
    void theEntryPointHoldsTheCountsAndTheDeclarations(@TempDir Path dir) throws Throwable {
        Path cases = suite(dir, 1, 3);
        fails(run(cases, Set.of(), new HubSuite.Counts(2, Map.of())), "the suite at the pin comes to");
        fails(run(cases, Set.of("lone_surrogates"), new HubSuite.Counts(1, Map.of())),
                "which marks no case of the suite");
        assertNull(run(cases, Set.of("count", "write_reasons"), new HubSuite.Counts(1, Map.of())),
                "a capability of an answer may be declared whatever the suite marks, and skips no case");
    }

    /** The entry point refuses a suite of a version it does not read, and judges no case of it. */
    @Test
    void theEntryPointRefusesAnotherVersion(@TempDir Path dir) throws Throwable {
        fails(run(suite(dir, 1, 2)), "it is written to version 2 of the case format; this reader reads version 3");
    }
}
