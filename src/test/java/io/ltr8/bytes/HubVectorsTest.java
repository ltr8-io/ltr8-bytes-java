package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Counts;
import io.ltr8.vectors.HubSuite.Format;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * The hub's conformance suite, at version 3 of the case format, which {@link HubSuite} reads: every case judged by
 * {@link FormatReads} through every read and every write of the formats it is asked of, each answer held whole to the
 * case's by {@link HubAnswers}, and the runner's own tallies held to their figures at the pin.
 */
class HubVectorsTest {

    // Every format names the option: base32 and base16 make no parser with it set, and read as without it unset.
    private static final Set<String> OPTIONS = Set.of("length", "min_length", "max_length",
            FormatReads.MISSING_PADDING);
    private static final Map<String, Format> FORMATS = Map.of(
            "base64", format("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
            "base64url", format("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
            "base32", format("LENGTH", "CHARACTER", "PADDING"),
            "base16", format("LENGTH", "CHARACTER"));

    /**
     * The capabilities this port declares it lacks: none. It reads octets and lone surrogates, its format takes every
     * option and the write's refusal carries its constraint and count; so the judge compares every count and every
     * refused write's constraint.
     */
    private static final Set<String> LACKS = Set.of();

    /** Each reason names an index but {@code LENGTH}; the three lengths are the constraints, and only one has a default. */
    private static Format format(String... reasons) {
        Map<String, Boolean> indexed = new HashMap<>();
        for (String reason : reasons) {
            indexed.put(reason, !reason.equals("LENGTH"));
        }
        return new Format(OPTIONS, indexed, HubSuite.LENGTHS, Set.of("max_length")).writer(Set.of(), Set.of());
    }

    /** What the suite at {@code SUITE_PIN} comes to: the cases asked, and none skipped. It changes with the pin. */
    private static final Counts COUNTS = new Counts(6766, Map.of());

    /**
     * The runner's tallies over the suite at {@code SUITE_PIN}, in the order {@link HubAnswers.Tally#all} gives them:
     * the cases judged, the answers compared, those of a constraint, the checks, and the texts refused for a length
     * that were written again and that were refused again. They move with the pin, as {@link #COUNTS} does.
     */
    /** How often the suite at the pin asks each entry point, over every case and every format it is asked of. */
    private static final Map<String, Integer> ASKED = Map.ofEntries(
            Map.entry("count(CharSequence, int, int)", 4_095),
            Map.entry("count(byte[], int, int)", 7_394),
            Map.entry("isValid(CharSequence)", 11_831),
            Map.entry("isValid(CharSequence, int, int)", 11_831),
            Map.entry("isValid(byte[], int, int)", 27_226),
            Map.entry("isWritable(CharSequence)", 11_831),
            Map.entry("isWritable(byte[])", 5_240),
            Map.entry("isWritable(byte[], int, int)", 5_240),
            Map.entry("read(byte[], int, CharSequence)", 11_831),
            Map.entry("read(byte[], int, CharSequence, int, int)", 11_831),
            Map.entry("read(byte[], int, byte[], int, int)", 27_226),
            Map.entry("readBytes(CharSequence)", 23_662),
            Map.entry("readBytes(CharSequence, int, int)", 35_493),
            Map.entry("readBytes(byte[], int, int)", 27_226),
            Map.entry("readString(CharSequence)", 11_831),
            Map.entry("readString(CharSequence, int, int)", 11_831),
            Map.entry("readString(byte[], int, int)", 27_226),
            Map.entry("readValue(CharSequence, BytesValue)", 11_831),
            Map.entry("readValue(CharSequence, int, int, BytesValue)", 11_831),
            Map.entry("readValue(byte[], int, int, BytesValue)", 27_226),
            Map.entry("tryRead(byte[], int, CharSequence)", 11_831),
            Map.entry("tryRead(byte[], int, CharSequence, int, int)", 11_831),
            Map.entry("tryRead(byte[], int, byte[], int, int)", 27_226),
            Map.entry("tryReadBytes(CharSequence)", 11_831),
            Map.entry("tryReadBytes(CharSequence, int, int)", 11_831),
            Map.entry("tryReadBytes(byte[], int, int)", 27_226),
            Map.entry("tryReadString(CharSequence)", 11_831),
            Map.entry("tryReadString(CharSequence, int, int)", 11_831),
            Map.entry("tryReadString(byte[], int, int)", 27_226),
            Map.entry("tryReadValue(CharSequence, BytesValue)", 11_831),
            Map.entry("tryReadValue(CharSequence, int, int, BytesValue)", 11_831),
            Map.entry("tryReadValue(byte[], int, int, BytesValue)", 27_226),
            Map.entry("write(StringBuilder, String)", 11_831),
            Map.entry("write(StringBuilder, byte[])", 5_240),
            Map.entry("write(StringBuilder, byte[], int, int)", 5_240),
            Map.entry("write(byte[], int, byte[], int, int)", 5_240));

    private static final List<Integer> TALLIES = List.of(6766, 481_637, 25_506, 73_199, 199, 481);

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        HubAnswers.Tally.begin();
        Entries.reset();
        List<DynamicTest> tests = new ArrayList<>(HubSuite.tests("ltr8-bytes", FORMATS, HubVectorsTest::marks, LACKS,
                COUNTS, HubVectorsTest::judge));
        tests.add(DynamicTest.dynamicTest("the runner's tallies", () -> tallies(TALLIES)));
        tests.add(DynamicTest.dynamicTest("the entry points asked", () -> asked(ASKED)));
        return tests;
    }

    /**
     * Holds the count of each entry point asked over the suite to {@code expected}: every one of the format's is
     * asked, and none is asked less or more than the suite at the pin asks it.
     */
    static void asked(Map<String, Integer> expected) {
        assertEquals(new TreeMap<>(expected), new TreeMap<>(Entries.counted()), "fault of the reader: the count of"
                + " each entry point asked over the suite, against the suite's at the pin");
        assertEquals(Set.copyOf(Entries.NAMES), expected.keySet(), "fault of the reader: an entry point never asked");
    }

    /** Holds the runner's tallies to {@code expected}, as {@link HubAnswers.Tally#all} lists them. */
    static void tallies(List<Integer> expected) {
        assertEquals(expected, HubAnswers.Tally.all(), "fault of the reader: its tallies of the cases judged, the"
                + " answers compared, those of a constraint, the checks, and the texts written again and refused"
                + " again, against the suite's at the pin");
    }

    private static List<String> judge(Case c) {
        return HubAnswers.judged(c, () -> FormatReads.judge(c));
    }

    /**
     * The README's capability of this hub's own: {@code allow_missing_padding} marks a case whose options name it, set
     * or {@code false}, and every case of {@code choice-missing-padding}.
     */
    static List<String> marks(Case c) {
        return c.option(FormatReads.MISSING_PADDING) != null || c.id().startsWith("choice-missing-padding.")
                ? List.of(FormatReads.MISSING_PADDING) : List.of();
    }

    /**
     * The README states what the runner takes as given: no writer's reason, no writer's option and no limit, and the
     * default and the ceiling of {@code max_length} that {@link HubAnswers#bound} holds a refusal to.
     */
    @Test
    void theReadmesListsAreTheRunners() throws IOException {
        String readme = Files.readString(Path.of(".suite", "cases", "README.md"), StandardCharsets.UTF_8);
        assertTrue(section(readme, "The writer's reasons").contains("\nNo format of this library has a writer's reason.\n"));
        assertTrue(section(readme, "The writer's options").contains("\nNo option of this library is a writer's.\n"));
        assertTrue(section(readme, "The limits").contains("\nNo refusal of this library is a limit.\n"));
        assertTrue(section(readme, "The limits").contains(
                "| `base64`, `base64url`, `base32`, `base16`, in octets decoded | 16 MiB | 128 MiB |"));
        assertTrue(section(readme, "The options").contains("| 16 MiB, or 128 MiB where `length` is set |"));
        assertTrue(section(readme, "The options").contains("16 MiB is 16,777,216 octets, and 128 MiB is 134,217,728."));
        assertEquals(16L << 20, HubAnswers.DEFAULT_MAX_LENGTH);
        assertEquals(128L << 20, HubAnswers.GREATEST_LENGTH);
    }

    private static String section(String readme, String heading) {
        int from = readme.indexOf("\n## " + heading + "\n");
        assertTrue(from >= 0, "the suite's README has no section " + heading);
        int to = readme.indexOf("\n## ", from + 1);
        return to < 0 ? readme.substring(from) : readme.substring(from, to);
    }
}
