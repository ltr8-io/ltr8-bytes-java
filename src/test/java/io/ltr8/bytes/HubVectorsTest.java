package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Counts;
import io.ltr8.vectors.HubSuite.Format;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The hub's conformance suite, at version 3 of the case format, which {@link HubSuite} reads: every case judged by
 * {@link FormatReads} through every read and every write of the formats it is asked of, each answer held whole to the
 * case's by {@link HubAnswers}; the README's lists of what the runner takes as given held to the runner's; and the
 * runner's own tallies, and the count of each site asked, held to their figures at the pin.
 */
class HubVectorsTest {

    private static final String HUB = "ltr8-bytes";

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
    static final Counts COUNTS = new Counts(6790, Map.of());

    /** How often the suite at the pin asks each site, over every case and every format it is asked of. */
    static final Map<String, Integer> ASKED = Map.ofEntries(
            Map.entry("count(CharSequence, int, int)[String, a range]", 3_697),
            Map.entry("count(CharSequence, int, int)[String, whole]", 398),
            Map.entry("count(byte[], int, int)[a range]", 3_697),
            Map.entry("count(byte[], int, int)[whole]", 3_697),
            Map.entry("isValid(CharSequence)[String]", 11_855),
            Map.entry("isValid(CharSequence, int, int)[String, a range]", 11_855),
            Map.entry("isValid(byte[], int, int)[a range]", 13_637),
            Map.entry("isValid(byte[], int, int)[whole]", 13_637),
            Map.entry("isWritable(CharSequence)[String]", 11_855),
            Map.entry("isWritable(byte[])", 5_240),
            Map.entry("isWritable(byte[], int, int)[a range]", 5_240),
            Map.entry("read(byte[], int, CharSequence)[StringBuilder]", 11_855),
            Map.entry("read(byte[], int, CharSequence, int, int)[String, a range]", 11_855),
            Map.entry("read(byte[], int, byte[], int, int)[a range]", 13_637),
            Map.entry("read(byte[], int, byte[], int, int)[whole]", 13_637),
            Map.entry("readBytes(CharSequence)[CharBuffer]", 11_855),
            Map.entry("readBytes(CharSequence)[String]", 11_855),
            Map.entry("readBytes(CharSequence, int, int)[CharBuffer, a range]", 11_855),
            Map.entry("readBytes(CharSequence, int, int)[String, a range]", 11_855),
            Map.entry("readBytes(CharSequence, int, int)[StringBuilder, a range]", 11_855),
            Map.entry("readBytes(byte[], int, int)[a range]", 13_637),
            Map.entry("readBytes(byte[], int, int)[whole]", 13_637),
            Map.entry("readString(CharSequence)[String]", 11_855),
            Map.entry("readString(CharSequence, int, int)[StringBuilder, a range]", 11_855),
            Map.entry("readString(byte[], int, int)[a range]", 13_637),
            Map.entry("readString(byte[], int, int)[whole]", 13_637),
            Map.entry("readValue(CharSequence, BytesValue)[String]", 11_855),
            Map.entry("readValue(CharSequence, int, int, BytesValue)[StringBuilder, a range]", 11_855),
            Map.entry("readValue(byte[], int, int, BytesValue)[a range]", 13_637),
            Map.entry("readValue(byte[], int, int, BytesValue)[whole]", 13_637),
            Map.entry("tryRead(byte[], int, CharSequence)[String]", 11_855),
            Map.entry("tryRead(byte[], int, CharSequence, int, int)[String, a range]", 11_855),
            Map.entry("tryRead(byte[], int, byte[], int, int)[a range]", 13_637),
            Map.entry("tryRead(byte[], int, byte[], int, int)[whole]", 13_637),
            Map.entry("tryReadBytes(CharSequence)[String]", 11_855),
            Map.entry("tryReadBytes(CharSequence, int, int)[String, a range]", 11_855),
            Map.entry("tryReadBytes(byte[], int, int)[a range]", 13_637),
            Map.entry("tryReadBytes(byte[], int, int)[whole]", 13_637),
            Map.entry("tryReadString(CharSequence)[String]", 11_855),
            Map.entry("tryReadString(CharSequence, int, int)[String, a range]", 11_855),
            Map.entry("tryReadString(byte[], int, int)[a range]", 13_637),
            Map.entry("tryReadString(byte[], int, int)[whole]", 13_637),
            Map.entry("tryReadValue(CharSequence, BytesValue)[String]", 11_855),
            Map.entry("tryReadValue(CharSequence, int, int, BytesValue)[String, a range]", 11_855),
            Map.entry("tryReadValue(byte[], int, int, BytesValue)[a range]", 13_637),
            Map.entry("tryReadValue(byte[], int, int, BytesValue)[whole]", 13_637),
            Map.entry("write(StringBuilder, String)", 11_855),
            Map.entry("write(StringBuilder, byte[])", 5_240),
            Map.entry("write(StringBuilder, byte[], int, int)[a range]", 5_240),
            Map.entry("write(byte[], int, byte[], int, int)[a range]", 5_240));

    /**
     * The runner's tallies over the suite at {@code SUITE_PIN}, in the order {@link HubAnswers.Tally#all} gives them:
     * the cases judged, the answers compared, those of a constraint, the checks, and the texts refused for a length
     * that were written again and that were refused again. They move with the pin, as {@link #COUNTS} does.
     */
    static final List<Integer> TALLIES = List.of(6790, 482_501, 25_826, 73_319, 199, 489);

    /** The names of the suite's last three tests, of the README's lists, the tallies and the sites asked. */
    static final String README = "the README's writer's reasons, writer's options and limits";
    static final String TALLIED = "the runner's tallies";
    static final String ASKED_AT = "the sites asked";

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        return tests(HubSuite.casesDirectory(HUB), COUNTS, TALLIES, ASKED);
    }

    /**
     * The suite's tests, of the suite in {@code cases}: every case judged, and three last tests, of the README's lists
     * of what the runner takes as given, held to the runner's ({@link #readme}); of the runner's tallies, held to
     * {@code tallies}; and of how often each site is asked, held to {@code asked}. The runner's own tests give it a
     * planted suite and planted figures.
     */
    static List<DynamicTest> tests(Path cases, Counts counts, List<Integer> tallies, Map<String, Integer> asked) {
        HubAnswers.Tally.begin();
        Entries.reset();
        List<DynamicTest> tests = new ArrayList<>(HubSuite.tests(cases, HUB, FORMATS, HubVectorsTest::marks, LACKS,
                counts, HubVectorsTest::judge));
        tests.add(DynamicTest.dynamicTest(README, () -> {
            List<String> faults = readme(Files.readString(cases.resolve("README.md"), StandardCharsets.UTF_8));
            assertEquals(List.of(), faults, String.join("\n", faults));
        }));
        tests.add(DynamicTest.dynamicTest(TALLIED, () -> tallies(tallies)));
        tests.add(DynamicTest.dynamicTest(ASKED_AT, () -> asked(asked)));
        return tests;
    }

    /**
     * Holds the count of each site asked over the suite to {@code expected}: every one of the format's entry points
     * is asked, and no site is asked less or more than the suite at the pin asks it.
     */
    static void asked(Map<String, Integer> expected) {
        assertEquals(new TreeMap<>(expected), new TreeMap<>(Entries.counted()), "fault of the reader: the count of"
                + " each site asked over the suite, against the suite's at the pin");
        assertEquals(new TreeSet<>(Entries.NAMES), expected.keySet().stream().map(Entries::base)
                .collect(Collectors.toCollection(TreeSet::new)), "fault of the reader: an entry point never asked");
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

    private static final Pattern ROW = Pattern.compile("\\| `([A-Za-z0-9_]+)` \\| ([^|]*) \\|.*");
    private static final Pattern QUOTED = Pattern.compile("`([a-z0-9-]+)`");

    /**
     * Where the README parts from what the runner takes as given: the rows of The writer's reasons and The writer's
     * options, each naming a reason or an option and the formats it is of, against the formats' own, which are none,
     * with the sentence that says so; the sentence that no refusal is a limit; and the default and the ceiling of
     * {@code max_length} that {@link HubAnswers#bound} holds a refusal to.
     */
    static List<String> readme(String readme) {
        List<String> faults = new ArrayList<>();
        for (boolean reasons : new boolean[] {true, false}) {
            String heading = reasons ? "The writer's reasons" : "The writer's options";
            String section = section(readme, heading);
            if (section == null) {
                faults.add("fault of the suite: its README has no section " + heading);
                continue;
            }
            Map<String, Set<String>> listed = new TreeMap<>();
            FORMATS.keySet().forEach(format -> listed.put(format, new TreeSet<>()));
            for (String line : section.lines().toList()) {
                Matcher row = ROW.matcher(line);
                if (row.matches()) {
                    for (Matcher of = QUOTED.matcher(row.group(2)); of.find(); ) {
                        listed.computeIfAbsent(of.group(1), format -> new TreeSet<>()).add(row.group(1));
                    }
                }
            }
            boolean none = true;
            for (Map.Entry<String, Set<String>> named : listed.entrySet()) {
                Format format = FORMATS.get(named.getKey());
                Set<String> declared = format == null ? Set.of()
                        : new TreeSet<>(reasons ? format.writerReasons() : format.writerOptions());
                none &= declared.isEmpty();
                if (format == null || !declared.equals(named.getValue())) {
                    faults.add("fault of the suite or of the reader: the README's " + heading + " of " + named.getKey()
                            + " are " + named.getValue() + ", and the reader's " + declared);
                }
            }
            String sentence = reasons ? "No format of this library has a writer's reason."
                    : "No option of this library is a writer's.";
            if (none != section.contains("\n" + sentence + "\n")) {
                faults.add("fault of the suite or of the reader: the README's " + heading + (none ? " do not say "
                        : " say ") + "\"" + sentence + "\", and the reader declares " + (none ? "none" : "some"));
            }
        }
        String limits = section(readme, "The limits");
        if (limits == null || !limits.contains("\nNo refusal of this library is a limit.\n")
                || !limits.contains("| `base64`, `base64url`, `base32`, `base16`, in octets decoded | 16 MiB"
                        + " | 128 MiB |")) {
            faults.add("fault of the suite or of the reader: the README's The limits do not say that no refusal is a"
                    + " limit, and that max_length is 16 MiB by default and 128 MiB at most");
        }
        String options = section(readme, "The options");
        if (options == null || !options.contains("| 16 MiB, or 128 MiB where `length` is set |")
                || !options.contains("16 MiB is 16,777,216 octets, and 128 MiB is 134,217,728.")) {
            faults.add("fault of the suite or of the reader: the README's The options do not give max_length's"
                    + " default as 16 MiB, or 128 MiB where length is set");
        }
        if (HubAnswers.DEFAULT_MAX_LENGTH != 16L << 20 || HubAnswers.GREATEST_LENGTH != 128L << 20) {
            faults.add("fault of the reader: its max_length is not 16 MiB by default and 128 MiB at most");
        }
        return faults;
    }

    /** The section of {@code readme} under {@code heading}, to the next, or null where it has none. */
    private static String section(String readme, String heading) {
        int from = readme.indexOf("\n## " + heading + "\n");
        if (from < 0) {
            return null;
        }
        int to = readme.indexOf("\n## ", from + 1);
        return to < 0 ? readme.substring(from) : readme.substring(from, to);
    }
}
