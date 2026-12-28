package io.ltr8.vectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The reader's faults of a case, judged by planted files: what it must find before any port is asked the case. The
 * planted format has a bound on the value, {@code max}, beside the lengths, so that a count beside a constraint that
 * is no length can be planted, which no format of this hub has.
 */
class HubSuiteCaseFaultsTest {

    private static final Map<String, HubSuite.Format> FORMATS = Map.of("base64", new HubSuite.Format(
            Set.of("min_length", "max_length", "length", "max"), Map.of("CHARACTER", true, "LENGTH", false),
            Set.of("min_length", "max_length", "length", "max"), Set.of("max_length")).writer(Set.of(), Set.of()));

    /** The faults of a file of one case, of the keys after its id and format. */
    private static List<String> faults(Path dir, String keys) throws IOException {
        Path file = dir.resolve("fam.json");
        Files.writeString(file, "{\"family\": \"fam\", \"about\": \"A test.\", \"cases\": [\n"
                + "{\"id\": \"fam.1\", \"format\": \"base64\", " + keys + "}\n"
                + "]}\n", StandardCharsets.US_ASCII);
        return HubSuite.read(file, FORMATS, c -> List.of(), new HashMap<>()).faults();
    }

    /** The one fault of a file of one case, which names what is wrong of it in {@code says}. */
    private static void fault(Path dir, String keys, String says) throws IOException {
        List<String> faults = faults(dir, keys);
        assertEquals(1, faults.size(), () -> "one fault, saying \"" + says + "\": " + faults);
        assertTrue(faults.get(0).contains(says), () -> "the fault says \"" + says + "\": " + faults.get(0));
    }

    /** A count beside a refusal for a length alone, and always there, each refused by the check that says so. */
    @Test
    void aCountIsHeldToARefusalForALength(@TempDir Path dir) throws IOException {
        String noCount = "bounds a length, and the refusal holds no count";
        String misplaced = "holds a count beside no constraint that bounds a length";
        String bounded = "\"options\": {\"max_length\": 1}, \"input\": \"TWE=\", \"refused\": ";
        assertEquals(List.of(), faults(dir, bounded + "{\"constraint\": \"max_length\", \"count\": 2}"));
        fault(dir, bounded + "{\"constraint\": \"max_length\"}", noCount);
        fault(dir, bounded + "{\"constraint\": \"max_length\", \"count\": -1}", "not an integer of zero or more");
        fault(dir, "\"input\": \"TW$=\", \"refused\": {\"reason\": \"CHARACTER\", \"index\": 2, \"count\": 4}",
                misplaced);
        String max = "\"options\": {\"max\": 1}, \"input\": \"TWE=\", \"refused\": ";
        assertEquals(List.of(), faults(dir, max + "{\"constraint\": \"max\"}"));
        fault(dir, max + "{\"constraint\": \"max\", \"count\": 2}", misplaced);
        String value = "\"options\": {\"length\": 1}, \"value\": \"4d61\", \"refused\": ";
        assertEquals(List.of(), faults(dir, value + "{\"constraint\": \"length\", \"count\": 2}"));
        fault(dir, value + "{\"constraint\": \"length\"}", noCount);
    }

    /** {@code max_length} has a default and may be broken unset; {@code length} has none. */
    @Test
    void aLengthUnsetIsBrokenOnlyWhereItHasADefault(@TempDir Path dir) throws IOException {
        assertEquals(List.of(), faults(dir, "\"input\": \"TWE=\", \"refused\": {\"constraint\": \"max_length\","
                + " \"count\": 2}"));
        assertEquals(1, faults(dir, "\"input\": \"TWE=\", \"refused\": {\"constraint\": \"length\", \"count\": 2}")
                .size(), "a length the case does not set");
    }

    /** An index counts the text's code points and its end is its length: an index past it is the case's fault. */
    @Test
    void anIndexPastTheEndOfItsTextIsAFaultOfTheCase(@TempDir Path dir) throws IOException {
        assertEquals(List.of(), faults(dir, "\"input\": \"TW\\ud83d\\ude00\", \"refused\": {\"reason\": \"CHARACTER\","
                + " \"index\": 3}"));
        List<String> past = faults(dir, "\"input\": \"TW\\ud83d\\ude00\", \"refused\": {\"reason\": \"CHARACTER\","
                + " \"index\": 4}");
        assertTrue(past.size() == 1 && past.get(0).contains("past the end of its text"), past.toString());
        List<String> octets = faults(dir, "\"octets\": \"54ff\", \"refused\": {\"reason\": \"CHARACTER\", \"index\": 3}");
        assertTrue(octets.size() == 1 && octets.get(0).contains("past the end of its text"), octets.toString());
    }

    /** What a case marks: the capabilities of an answer, and a write's option, which no option of this hub's is. */
    @Test
    void aCaseMarksTheCapabilitiesItAsks(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("fam.json");
        Files.writeString(file, "{\"family\": \"fam\", \"about\": \"A test.\", \"cases\": [\n"
                + "{\"id\": \"fam.1\", \"format\": \"base64\", \"options\": {\"length\": 1}, \"value\": \"4d61\","
                + " \"refused\": {\"constraint\": \"length\", \"count\": 2}},\n"
                + "{\"id\": \"fam.2\", \"format\": \"base64\", \"value\": \"4d61\", \"written\": \"TWE=\"},\n"
                + "{\"id\": \"fam.3\", \"format\": \"base64\", \"octets\": \"54ff\", \"refused\": {\"reason\":"
                + " \"CHARACTER\", \"index\": 1}}\n"
                + "]}\n", StandardCharsets.US_ASCII);
        List<HubSuite.Marked> cases = HubSuite.read(file, FORMATS, c -> List.of(), new HashMap<>()).cases();
        assertEquals(List.of(List.of("write_options", "write_reasons", "count"), List.of(), List.of("octets")),
                cases.stream().map(HubSuite.Marked::marks).toList());
    }
}
