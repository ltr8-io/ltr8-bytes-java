package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.bytes.Entries.Plant;
import io.ltr8.bytes.Entries.Wrong;
import io.ltr8.bytes.HubAnswers.Answer;
import io.ltr8.bytes.HubAnswers.Answered;
import io.ltr8.bytes.HubAnswers.Answering;
import io.ltr8.bytes.HubAnswers.Kind;
import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Refusal;
import java.io.IOException;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The suite's runner, judged by answers planted in it: each answer a port could give wrongly gives a difference, and
 * the right one none. The suite passing shows a right port agrees with the runner; this shows the runner sees a wrong
 * one, part by part, which no tally of the runner's own can, since a comparison turned off still counts.
 */
class HubRunnerTest {

    private static final Answer READ = Answer.value("4d61");
    private static final Answer CHARACTER = Answer.syntax("CHARACTER", 2);
    private static final Answer MAX = Answer.constraint("MAX_LENGTH", 5L, 3L);

    private static List<String> same(Answer expected, Answer actual) {
        List<String> differences = new ArrayList<>();
        HubAnswers.same("r", expected, actual, differences);
        return differences;
    }

    /** Every part of an answer is compared: each planted wrong part differs, and the right answer does not. */
    @Test
    void aWrongAnswerOfEachPartDiffers() {
        assertEquals(List.of(), same(READ, Answer.value("4d61")));
        assertEquals(List.of(), same(CHARACTER, Answer.syntax("CHARACTER", 2)));
        assertEquals(List.of(), same(MAX, Answer.constraint("MAX_LENGTH", 5L, 3L)));
        assertFalse(same(READ, CHARACTER).isEmpty(), "the verdict: a refusal of a text read");
        assertFalse(same(CHARACTER, READ).isEmpty(), "the verdict: a value of a text refused");
        assertFalse(same(READ, Answer.value("4d62")).isEmpty(), "the value read");
        assertFalse(same(Answer.value("TWE="), Answer.value("TWE")).isEmpty(), "the text written");
        assertFalse(same(CHARACTER, Answer.syntax("PADDING", 2)).isEmpty(), "the reason");
        assertFalse(same(CHARACTER, Answer.syntax("CHARACTER", 3)).isEmpty(), "the index");
        assertFalse(same(Answer.syntax("LENGTH", null), Answer.syntax("LENGTH", 0)).isEmpty(), "an index where none is");
        assertFalse(same(MAX, Answer.constraint("LENGTH", 5L, 3L)).isEmpty(), "the constraint");
        assertFalse(same(MAX, Answer.constraint("MAX_LENGTH", 6L, 3L)).isEmpty(), "the count");
        assertFalse(same(MAX, Answer.constraint("MAX_LENGTH", null, 3L)).isEmpty(), "no count");
        assertFalse(same(MAX, Answer.constraint("MAX_LENGTH", 5L, 4L)).isEmpty(), "the bound");
        assertFalse(same(MAX, Answer.constraint("MAX_LENGTH", 5L, null)).isEmpty(), "no bound");
        Answer length = Answer.constraint("LENGTH", 2L, 3L);
        assertFalse(same(length, Answer.syntax("LENGTH", null)).isEmpty(), "the kind: a syntax LENGTH for the option");
        assertFalse(same(Answer.syntax("LENGTH", null), length).isEmpty(), "the kind: the option for a syntax LENGTH");
        assertFalse(same(READ, Answer.REFUSED).isEmpty(), "a quiet refusal of a text read");
        assertFalse(same(Answer.REFUSED, CHARACTER).isEmpty(), "a refusal with a reason where a quiet read answers");
        assertFalse(same(READ, Answer.raised(new IllegalStateException())).isEmpty(), "an exception");
    }

    /** An expected refusal for a length that holds no count or no bound is the reader's fault, whatever is answered. */
    @Test
    void aLengthExpectedWithoutItsFiguresIsAFaultOfTheReader() {
        Answer unbounded = Answer.constraint("MAX_LENGTH", 5L, null);
        assertFalse(same(unbounded, unbounded).isEmpty(), "no bound");
        Answer uncounted = Answer.constraint("MAX_LENGTH", null, 3L);
        assertFalse(same(uncounted, uncounted).isEmpty(), "no count");
    }

    /** What a quiet read and a read of the text itself are expected to give, from the answer of a read. */
    @Test
    void theAnswersOfAQuietReadAndOfAReadOfTheTextAreTheReads() {
        assertEquals(READ, READ.quiet());
        assertEquals(Answer.REFUSED, CHARACTER.quiet());
        assertEquals(Answer.REFUSED, MAX.quiet());
        assertEquals(Answer.value("TWE="), READ.as("TWE="));
        assertEquals(CHARACTER, CHARACTER.as("TW$="));
        assertEquals(MAX, MAX.as("TWE="));
    }

    private static Case refused(Map<String, Object> options, Refusal refused) {
        return new Case("t.1", "base64", options, "TWE=", null, null, refused, null, null);
    }

    /**
     * The bound of an expected length is the runner's own work: the option as the case sets it; for {@code max_length}
     * unset, 128 MiB beside a {@code length} and 16 MiB beside none.
     */
    @Test
    void anExpectedLengthIsBoundedByTheCaseOrTheDefault() {
        assertEquals(16_777_216L, HubAnswers.bound(null, "max_length"));
        assertEquals(16_777_216L, HubAnswers.bound(Map.of("min_length", BigInteger.ONE), "max_length"));
        assertEquals(134_217_728L, HubAnswers.bound(Map.of("length", BigInteger.TEN), "max_length"));
        assertEquals(3L, HubAnswers.bound(Map.of("max_length", BigInteger.valueOf(3), "length", BigInteger.TWO),
                "max_length"));
        assertEquals(10L, HubAnswers.bound(Map.of("length", BigInteger.TEN), "length"));
        assertEquals(4L, HubAnswers.bound(Map.of("min_length", BigInteger.valueOf(4)), "min_length"));
        assertThrows(IllegalArgumentException.class, () -> HubAnswers.bound(null, "min_length"));
        assertEquals(Answer.constraint("MAX_LENGTH", 2L, 134_217_728L), HubAnswers.refusal(refused(
                Map.of("length", BigInteger.TEN), new Refusal(null, null, "max_length", false, 2L))));
        assertEquals(Answer.constraint("MIN_LENGTH", 2L, 4L), HubAnswers.refusal(refused(
                Map.of("min_length", BigInteger.valueOf(4)), new Refusal(null, null, "min_length", false, 2L))));
    }

    /** The answer the case states is built from the case alone: the octets, the text written, or the refusal. */
    @Test
    void theExpectedAnswerIsTheCases() {
        Case read = new Case("t.2", "base64", null, "TWE=", null, null, null, "4d61", "TWE=");
        assertEquals(Answer.value("4d61"), HubAnswers.read(read));
        Case value = new Case("t.3", "base64", null, null, null, "4d61", null, null, "TWE=");
        assertEquals(Answer.value("TWE="), HubAnswers.write(value));
        Case character = refused(null, new Refusal("CHARACTER", 2, null, false));
        assertEquals(CHARACTER, HubAnswers.read(character));
        Case length = new Case("t.4", "base64", Map.of("max_length", BigInteger.ONE), null, null, "4d61",
                new Refusal(null, null, "max_length", false, 2L), null, null);
        assertEquals(Answer.constraint("MAX_LENGTH", 2L, 1L), HubAnswers.write(length));
    }

    /** The library's refusals and a caller's give their parts, the index in the case's units. */
    @Test
    void anAnswerIsWhatTheLibraryOrTheCallersRefusalGave() {
        assertEquals(Answer.value("x"), HubAnswers.answer(() -> "x", i -> i));
        assertEquals(Answer.syntax("CHARACTER", 2), HubAnswers.answer(() -> {
            throw new BytesSyntaxException(BytesEncoding.BASE64, Reason.CHARACTER, 5, "xyzTW$=", 3, 7);
        }, i -> i - 3));
        assertEquals(Answer.syntax("LENGTH", null), HubAnswers.answer(() -> {
            throw new BytesSyntaxException(BytesEncoding.BASE64, Reason.LENGTH, -1, "TWE", 0, 3);
        }, i -> i - 3));
        assertEquals(MAX, HubAnswers.answer(() -> {
            throw new BytesConstraintException(Constraint.MAX_LENGTH, 5, 3);
        }, i -> i));
        assertEquals(MAX, HubAnswers.answer(() -> {
            throw new Answered(MAX);
        }, i -> i));
        assertEquals(Kind.RAISED, HubAnswers.answer(() -> {
            throw new BytesSyntaxException(BytesEncoding.BASE64, Reason.CHARACTER, 1, "TW", 0, 2);
        }, i -> {
            throw new IllegalArgumentException("inside a character");
        }).kind());
        assertEquals(Kind.RAISED, HubAnswers.answer(() -> {
            throw new IllegalStateException();
        }, i -> i).kind());
        assertEquals(Answer.REFUSED, HubAnswers.quietly(java.util.Optional::empty));
        assertEquals(Answer.value("4d"), HubAnswers.quietly(() -> java.util.Optional.of("4d")));
    }

    /** A caller's refusal answers what it is handed, and that it was handed another format than its own. */
    @Test
    void aCallersRefusalAnswersWhatItIsHanded() {
        Answering answering = new Answering();
        BytesFormat format = FormatReads.format("base64", Map.of("max_length", BigInteger.ONE), answering);
        assertEquals(Answer.constraint("MAX_LENGTH", 2L, 1L), HubAnswers.answer(() -> {
            format.write(new StringBuilder(), new byte[2]);
            return "written";
        }, i -> i));
        assertEquals(Answer.constraint("MAX_LENGTH", 2L, 1L), HubAnswers.answer(() -> {
            format.readBytes("TWE=");
            return "read";
        }, i -> i));
        assertEquals(Answer.syntax("CHARACTER", 1), HubAnswers.answer(() -> {
            format.write(new StringBuilder(), "T$==");
            return "written";
        }, i -> i));
        assertThrows(Answered.class, () -> format.readBytes("TWE="), "the read's refusal is the caller's");
        assertThrows(Answered.class, () -> format.write(new StringBuilder(), new byte[2]),
                "the write's refusal is the caller's");
        assertEquals(Kind.RAISED, HubAnswers.answer(() -> {
            throw answering.length(BytesFormat.STANDARD, Constraint.MAX_LENGTH, 2, 1);
        }, i -> i).kind(), "another format handed");
        assertEquals(Kind.RAISED, HubAnswers.answer(() -> {
            throw answering.syntax("T$", 0, 2, BytesFormat.STANDARD, Reason.CHARACTER, 1);
        }, i -> i).kind(), "another format handed to a read's refusal");
    }

    private static List<String> check(Answer expected, boolean answered) {
        List<String> differences = new ArrayList<>();
        HubAnswers.check("c", expected, () -> answered, differences);
        return differences;
    }

    @Test
    void aCheckThatAnswersWronglyDiffers() {
        assertEquals(List.of(), check(READ, true));
        assertEquals(List.of(), check(MAX, false));
        assertFalse(check(READ, false).isEmpty(), "a check that answers false of a value written");
        assertFalse(check(MAX, true).isEmpty(), "a check that answers true of a refusal");
        List<String> raised = new ArrayList<>();
        HubAnswers.check("c", READ, () -> {
            throw new IllegalStateException();
        }, raised);
        assertFalse(raised.isEmpty(), "a check that raises");
    }

    private static List<String> write(Answer expected, Consumer<StringBuilder> write) {
        List<String> differences = new ArrayList<>();
        HubAnswers.write("w", expected, write, i -> i, differences);
        return differences;
    }

    private static Consumer<StringBuilder> refusing(Answer answer) {
        return sink -> {
            throw new Answered(answer);
        };
    }

    @Test
    void aWriteToASinkSeesWhatItAppendedAndARefusalThatAppended() {
        Answer written = Answer.value("TWE=");
        assertEquals(List.of(), write(written, sink -> sink.append("TWE=")));
        assertEquals(List.of(), write(MAX, refusing(MAX)));
        assertFalse(write(written, sink -> sink.append("TWF=")).isEmpty(), "another text");
        assertFalse(write(written, sink -> sink.replace(0, 1, "x").append("TWE=")).isEmpty(), "the sink's own text");
        assertFalse(write(written, refusing(MAX)).isEmpty(), "a refusal of a value written");
        assertFalse(write(MAX, sink -> sink.append("TWE=")).isEmpty(), "a text written for a refusal");
        assertFalse(write(MAX, sink -> {
            sink.append('T');
            throw new Answered(MAX);
        }).isEmpty(), "a sink appended to before the refusal");
    }

    private static List<String> into(Answer expected, ToIntFunction<byte[]> write) {
        List<String> differences = new ArrayList<>();
        HubAnswers.into("o", expected, 4, write, differences);
        return differences;
    }

    private static int writing(byte[] destination, String text, int at) {
        for (int i = 0; i < text.length(); i++) {
            destination[at + i] = (byte) text.charAt(i);
        }
        return at + text.length();
    }

    @Test
    void aWriteIntoAnArraySeesWhatItWroteAndWhereItWrote() {
        Answer written = Answer.value("TWE=");
        assertEquals(List.of(), into(written, d -> writing(d, "TWE=", HubAnswers.AT)));
        assertEquals(List.of(), into(MAX, d -> {
            throw new Answered(MAX);
        }));
        assertFalse(into(written, d -> writing(d, "TWF=", HubAnswers.AT)).isEmpty(), "another text");
        assertFalse(into(written, d -> {
            d[0] = 'x';
            return writing(d, "TWE=", HubAnswers.AT);
        }).isEmpty(), "a write before the offset");
        assertFalse(into(written, d -> {
            writing(d, "TWE=x", HubAnswers.AT);
            return HubAnswers.AT + 4;
        }).isEmpty(), "a write past the end it answered");
        assertFalse(into(MAX, d -> writing(d, "TWE=", HubAnswers.AT)).isEmpty(), "a text written for a refusal");
        assertFalse(into(MAX, d -> {
            d[HubAnswers.AT] = 'T';
            throw new Answered(MAX);
        }).isEmpty(), "a destination written to before the refusal");
    }

    /**
     * A case's own faults of the reader: a count it states that no comparison held, and a text refused for a length
     * that was neither written again nor refused when read again.
     */
    @Test
    void aCaseLeftUncomparedIsAFaultOfTheReader() {
        Case length = refused(Map.of("max_length", BigInteger.ONE), new Refusal(null, null, "max_length", false, 2L));
        List<String> none = new ArrayList<>();
        assertEquals(List.of("fault of the reader: it compared no count, and the case states 2"),
                readerFaults(HubAnswers.judged(length, () -> {
                    HubAnswers.again();
                    return List.of();
                })), "a count never compared");
        assertEquals(List.of("fault of the reader: it read nothing again of a text refused for max_length"),
                readerFaults(HubAnswers.judged(length, () -> {
                    HubAnswers.same("r", HubAnswers.refusal(length), HubAnswers.refusal(length), none);
                    return List.of();
                })), "a text neither written again nor read again");
        assertEquals(List.of(), readerFaults(HubAnswers.judged(length, () -> {
            HubAnswers.same("r", HubAnswers.refusal(length), HubAnswers.refusal(length), none);
            HubAnswers.again();
            return List.of();
        })));
        assertEquals(List.of(), readerFaults(HubAnswers.judged(length, () -> {
            HubAnswers.same("r", HubAnswers.refusal(length), HubAnswers.refusal(length), none);
            HubAnswers.unread(CHARACTER);
            return List.of();
        })));
        assertEquals(List.of(), none);
        int judged = HubAnswers.Tally.judged;
        HubAnswers.judged(length, List::of);
        assertEquals(judged + 1, HubAnswers.Tally.judged, "the wrapper counts the case");
        assertThrows(NullPointerException.class, () -> HubAnswers.unread(null));
        assertThrows(IllegalArgumentException.class, () -> HubAnswers.unread(MAX), "a length refused again");
        assertThrows(IllegalArgumentException.class, () -> HubAnswers.unread(Answer.REFUSED), "no reason");
    }

    /** The faults of the reader of a count or a text read again, without those of an entry point left unasked. */
    private static List<String> readerFaults(List<String> differences) {
        return differences.stream().filter(d -> !d.startsWith("fault of the reader: it asked no ")).toList();
    }

    /** The tallies are held to their figures: a planted figure fails, and the figures counted pass. */
    @Test
    void theTalliesAreHeldToTheirFigures() {
        HubAnswers.Tally.begin();
        Case c = new Case("t.1", "base64", Map.of("length", BigInteger.ONE), "TWE=", null, null,
                new Refusal(null, null, "length", false, 2L), null, null);
        assertEquals(List.of(), HubAnswers.judged(c, () -> FormatReads.judge(c)));
        List<Integer> counted = HubAnswers.Tally.all();
        assertEquals(1, counted.get(0));
        HubVectorsTest.tallies(counted);
        for (int i = 0; i < counted.size(); i++) {
            List<Integer> planted = new ArrayList<>(counted);
            planted.set(i, planted.get(i) + 1);
            assertThrows(AssertionError.class, () -> HubVectorsTest.tallies(planted), "the tally " + i);
        }
    }

    private static final byte[] HEX = "4d61".getBytes(StandardCharsets.US_ASCII);

    /** A case of each shape, of each verdict, and each kind of refusal, that together ask every site. */
    private static final List<Case> SHAPES = List.of(
            new Case("e.1", "base64", null, "TWE=", null, null, null, "4d61", "TWE="),
            new Case("e.2", "base64", null, "TW$=", null, null, new Refusal("CHARACTER", 2, null, false), null, null),
            new Case("e.3", "base64", null, "TWE", null, null, new Refusal("LENGTH", null, null, false), null, null),
            new Case("e.4", "base64", Map.of("length", BigInteger.ONE), "TWE=", null, null,
                    new Refusal(null, null, "length", false, 2L), null, null),
            new Case("e.5", "base64", null, null, null, "4d61", null, null, "TWE="),
            new Case("e.6", "base64", Map.of("length", BigInteger.ONE), null, null, "4d61",
                    new Refusal(null, null, "length", false, 2L), null, null),
            new Case("e.7", "base16", null, null, HEX, null, null, "4d61", "4d61"),
            new Case("e.8", "base64", Map.of("max_length", BigInteger.TWO), null, null, "4d61", null, null, "TWE="),
            new Case("e.9", "base16", Map.of("length", BigInteger.ONE), null, HEX, null,
                    new Refusal(null, null, "length", false, 2L), null, null));

    private static List<String> judgedShapes() {
        List<String> differences = new ArrayList<>();
        for (Case c : SHAPES) {
            differences.addAll(HubAnswers.judged(c, () -> FormatReads.judge(c)));
        }
        return differences;
    }

    /** Whether the case is refused for a length and its text, read again without the lengths, gives octets. */
    private static boolean writtenAgain(Case c) {
        return c.value() == null && c.refused() != null && c.refused().constraint() != null;
    }

    /** The sites the shapes ask, each under the name of a format it is asked of. */
    private static Set<String> askedOfTheShapes() {
        Set<String> sites = new TreeSet<>();
        SHAPES.forEach(c -> sites.addAll(HubAnswers.required(c, writtenAgain(c))));
        return sites;
    }

    /** What planting every site of every format, in every way, over the shapes showed. */
    record Proof(List<String> unseen, List<String> untaken, int pairs) {
    }

    /**
     * Plants each site of each format the shapes ask wrong alone, in each way and by one more and one less where a
     * figure is moved, and judges every shape by {@code judge}: the plants that took and were not seen, in a shape
     * where every way but a range must be seen or in every shape; the ways each site must take in some shape and did
     * not, its value, a range's start and end, and a sink's clearing; and the number of plants that took, over the
     * shapes.
     */
    static Proof prove(Function<Case, List<String>> judge) {
        List<String> unseen = new ArrayList<>();
        Set<String> took = new TreeSet<>();
        int pairs = 0;
        try {
            for (String asked : askedOfTheShapes()) {
                String format = asked.substring(0, asked.indexOf('.'));
                String site = asked.substring(asked.indexOf('.') + 1);
                for (Wrong wrong : Wrong.values()) {
                    boolean figure = wrong == Wrong.VALUE || wrong == Wrong.SYNTAX || wrong == Wrong.CONSTRAINT;
                    for (int by : figure ? new int[] {1, -1} : new int[] {1}) {
                        Entries.plant(new Plant(format, site, wrong, by));
                        boolean any = false;
                        boolean seen = false;
                        for (Case c : SHAPES) {
                            int before = Entries.took();
                            boolean differs = !judge.apply(c).isEmpty();
                            if (Entries.took() > before) {
                                pairs++;
                                any = true;
                                seen |= differs;
                                if (!differs && wrong != Wrong.FROM && wrong != Wrong.TO) {
                                    unseen.add(asked + " " + wrong + " by " + by + " in " + c.id());
                                }
                            }
                        }
                        if (any) {
                            took.add(asked + " " + wrong);
                            if (!seen && !UNSEEABLE.contains(asked + " " + wrong)) {
                                unseen.add(asked + " " + wrong + " by " + by + " in no shape");
                            }
                        }
                    }
                }
            }
        } finally {
            Entries.plant(null);
        }
        List<String> untaken = new ArrayList<>();
        for (String asked : askedOfTheShapes()) {
            List<Wrong> ways = new ArrayList<>(List.of(Wrong.VALUE));
            if (asked.contains("a range]")) {
                ways.addAll(List.of(Wrong.FROM, Wrong.TO));
            }
            if (asked.contains(".write(StringBuilder, ")) {
                ways.add(Wrong.SINK);
            }
            ways.stream().filter(wrong -> !took.contains(asked + " " + wrong))
                    .forEach(wrong -> untaken.add(asked + " " + wrong));
        }
        return new Proof(unseen, untaken, pairs);
    }

    /** Holds a proof to every plant seen and taken, and to the number of plants that took at the head. */
    static void proved(Proof proof) {
        assertEquals(List.of(), proof.unseen(), "plants that took and were not seen");
        assertEquals(List.of(), proof.untaken(), "plants that never took");
        assertEquals(PAIRS, proof.pairs(), "the plants that took, over the shapes");
    }

    private static List<String> judged(Case c) {
        return HubAnswers.judged(c, () -> FormatReads.judge(c));
    }

    /**
     * Each site of each format answering wrongly alone, in each way, fails: a wrong value, refusal or quiet refusal,
     * and a sink cleared, fail every shape where the plant took; a range read from 0 or to the end fails a shape. Every
     * site a shape asks takes its value planted, every range its start and its end, and every sink its clearing; the
     * plants that took over the shapes are held to their number, so a plant that no longer takes is seen. None planted
     * passes.
     */
    @Test
    void everySiteAnsweringWronglyAloneFails() {
        assertEquals(List.of(), judgedShapes());
        proved(prove(HubRunnerTest::judged));
        assertEquals(List.of(), judgedShapes());
    }

    /**
     * The proof sees what it must: a judge deaf to one site in one shape leaves a plant unseen there, though another
     * shape sees it; a judge deaf to a site of a range in every shape leaves its range unseen in any; a judge that
     * asks nothing leaves every plant untaken; and a proof with any plant unseen, any untaken, or another number of
     * plants taken fails.
     */
    @Test
    void theProofFailsAPlantUnseenOrUntaken() {
        String deafInOne = "format.readBytes(CharBuffer) ";
        String deafInAll = "format.readBytes(CharBuffer, from, to) ";
        Proof deaf = prove(c -> judged(c).stream()
                .filter(d -> !(c.id().equals("e.2") && d.startsWith(deafInOne)) && !d.startsWith(deafInAll)).toList());
        assertTrue(deaf.unseen().contains("format.readBytes(CharSequence)[CharBuffer] SYNTAX by 1 in e.2"),
                deaf.unseen()::toString);
        String range = "format.readBytes(CharSequence, int, int)[CharBuffer, a range] ";
        List<String> inNone = deaf.unseen().stream().filter(u -> u.endsWith(" in no shape")).toList();
        assertTrue(inNone.containsAll(List.of(range + "FROM by 1 in no shape", range + "TO by 1 in no shape")),
                inNone::toString);
        assertTrue(inNone.stream().allMatch(u -> u.startsWith(range)), inNone::toString);
        Proof none = prove(c -> List.of());
        assertTrue(none.untaken().contains("format.readBytes(CharSequence)[CharBuffer] VALUE"),
                none.untaken()::toString);
        assertEquals(0, none.pairs());
        assertThrows(AssertionError.class, () -> proved(new Proof(List.of("a plant"), List.of(), PAIRS)), "unseen");
        assertThrows(AssertionError.class, () -> proved(new Proof(List.of(), List.of("a plant"), PAIRS)), "untaken");
        assertThrows(AssertionError.class, () -> proved(new Proof(List.of(), List.of(), PAIRS + 1)), "the number");
        assertThrows(AssertionError.class, () -> proved(new Proof(List.of(), List.of(), PAIRS - 1)), "the number");
    }

    private static final int PAIRS = 1_740;

    /**
     * The plants no case can see: {@code STANDARD} refuses no write short of 16 MiB, so its check of a range of octets
     * answers true however many more octets it takes in.
     */
    private static final Set<String> UNSEEABLE = Set.of("STANDARD.isWritable(byte[], int, int)[a range] FROM",
            "STANDARD.isWritable(byte[], int, int)[a range] TO");

    /**
     * Each site tells its own as it is called, and a case whose shape asks one left unasked is a fault of the reader:
     * a write of a whole array in place of the write of a range tells the whole array's.
     */
    @Test
    void aSiteLeftUnaskedIsAFaultOfTheReader() {
        Case value = SHAPES.get(4);
        Entries.Points entries = Entries.of("format", BytesFormat.STANDARD);
        List<String> differences = HubAnswers.judged(value, () -> {
            entries.write(new StringBuilder(), new byte[] {0x4d, 0x61});
            entries.write(new StringBuilder(), new byte[] {0x4d, 0x61});
            return List.of();
        });
        assertTrue(differences.contains(
                "fault of the reader: it asked no format.write(StringBuilder, byte[], int, int)[a range]"),
                differences::toString);
        assertFalse(differences.contains("fault of the reader: it asked no format.write(StringBuilder, byte[])"),
                differences::toString);
        assertEquals(15 - 1, differences.size(), differences::toString);
        List<String> whole = HubAnswers.judged(value, () -> {
            byte[] octets = {0x4d, 0x61};
            entries.write(new StringBuilder(), octets, 0, octets.length);
            return List.of();
        });
        assertTrue(whole.contains("fault of the reader: it asked no format.write(StringBuilder, byte[], int, int)"
                + "[a range]"), "a whole array asked in place of a range: " + whole);
        List<String> host = HubAnswers.judged(SHAPES.get(0), () -> {
            entries.readBytes("TWE=");
            entries.readBytes("TWE=");
            return List.of();
        });
        assertTrue(host.contains("fault of the reader: it asked no format.readBytes(CharSequence)[CharBuffer]"),
                "a String asked in place of a CharBuffer: " + host);
        assertEquals(List.of(), HubAnswers.judged(value, () -> FormatReads.judge(value)));
    }

    /**
     * The entry points are the format's: every public method of a {@link BytesFormat} that takes an argument, found
     * by reflection, is one of {@link Entries#NAMES} and of {@link Entries.Points}, and no other is; each name the
     * handler looks a method up under holds that method, and a name planted with another's is seen; and the sites
     * each shape asks, under each format it is asked of.
     */
    @Test
    void eachShapeAsksItsSites() {
        assertEquals(36, Entries.NAMES.size());
        assertEquals(new TreeSet<>(Entries.NAMES), new TreeSet<>(Entries.reflected()), "the format's own");
        assertEquals(new TreeSet<>(Entries.NAMES), Entries.points(), "the entry points declared");
        assertEquals(List.of(), Entries.misfiled(Entries.methods()), "each name holds its own method");
        Map<String, Method> misfiled = new TreeMap<>(Entries.methods());
        misfiled.put("isWritable(CharSequence)", misfiled.get("isValid(CharSequence)"));
        assertEquals(List.of("isWritable(CharSequence)"), Entries.misfiled(misfiled), "a name holding another's");
        assertEquals(24 + 20 + 5, Stream.of(Entries.OF_TEXT, Entries.OF_OCTETS, Entries.OF_VALUE)
                .flatMap(List::stream).distinct().count());
        assertEquals(Set.copyOf(Entries.NAMES), Stream.of(Entries.OF_TEXT, Entries.OF_OCTETS, Entries.OF_VALUE)
                .flatMap(List::stream).map(Entries::base).collect(Collectors.toSet()), "every entry point has a site");
        assertEquals(3 * (24 + 20 + 5), HubAnswers.required(SHAPES.get(0), false).size(), "a text read");
        assertEquals(3 * (23 + 18), HubAnswers.required(SHAPES.get(1), false).size(), "a text refused");
        assertEquals(2 * (23 + 18 + 5 + 1), HubAnswers.required(SHAPES.get(3), true).size(), "a text written again");
        assertEquals(2 * (23 + 18), HubAnswers.required(SHAPES.get(3), false).size(), "a text not of the format");
        assertEquals(3 * 5, HubAnswers.required(SHAPES.get(4), false).size(), "a value");
        assertEquals(2 * (20 + 5), HubAnswers.required(SHAPES.get(6), false).size(), "octets read, of no STANDARD");
        assertEquals(2 * (18 + 5 + 1), HubAnswers.required(SHAPES.get(8), true).size(), "octets written again");
        assertEquals(2 * 23, HubAnswers.required(new Case("e.10", "base64", Map.of("length", BigInteger.ONE),
                "\uD800", null, null, new Refusal("CHARACTER", 0, null, false), null, null), false).size(),
                "a text of no UTF-8");
        assertEquals(Set.of(), HubAnswers.required(new Case("e.11", "base64", Map.of("length", BigInteger.TWO), null,
                null, null, new Refusal(null, null, null, true), null, null), false), "options refused");
    }

    /**
     * The text before and after a range is no part of any text: each of its characters, a whole quantum of it, is
     * refused by every format at its first, and a text of the format with it before or after is refused. So a read
     * that takes it in answers otherwise than the read of the range alone.
     */
    @Test
    void theTextAboutARangeIsReadByNoFormat() {
        assertFalse(FormatReads.BEFORE.isEmpty(), "the text before a range");
        assertFalse(FormatReads.AFTER.isEmpty(), "the text after a range");
        for (BytesEncoding encoding : BytesEncoding.values()) {
            for (boolean missing : new boolean[] {false, true}) {
                if (missing && encoding != BytesEncoding.BASE64 && encoding != BytesEncoding.BASE64URL) {
                    continue;
                }
                BytesFormat format = BytesFormat.builder().encoding(encoding).allowMissingPadding(missing).build();
                for (char ch : (FormatReads.BEFORE + FormatReads.AFTER).toCharArray()) {
                    String quantum = String.valueOf(ch).repeat((int) encoding.textLength(1));
                    BytesSyntaxException e = assertThrows(BytesSyntaxException.class, () -> format.readBytes(quantum));
                    assertEquals(Reason.CHARACTER, e.reason(), encoding + " of " + ch);
                    assertEquals(0, e.index(), encoding + " of " + ch);
                }
                StringBuilder text = new StringBuilder();
                format.write(text, new byte[] {0x4d, 0x61, 0x6e, 0x4d});
                assertFalse(format.isValid(FormatReads.BEFORE + text), encoding + ", the text before");
                assertFalse(format.isValid(text + FormatReads.AFTER), encoding + ", the text after");
            }
        }
    }

    /**
     * The suite's last tests, of the README's lists, the tallies and the sites asked, each fail through the suite's
     * own entry point where it is planted: a writer's option listed in a copy of the suite's README, a tally one more,
     * and a site asked once more than the suite asks it. The cases and the suite's own test pass.
     */
    @Test
    void theSuitesLastTestsFailWherePlanted(@TempDir Path dir) throws Throwable {
        Path cases = HubSuite.casesDirectory("ltr8-bytes");
        try (Stream<Path> files = Files.list(cases)) {
            for (Path file : files.toList()) {
                Files.copy(file, dir.resolve(file.getFileName()));
            }
        }
        String options = "\nNo option of this library is a writer's.\n";
        String readme = Files.readString(dir.resolve("README.md"), StandardCharsets.UTF_8);
        assertTrue(readme.contains(options));
        Files.writeString(dir.resolve("README.md"), readme.replace(options, options
                + "\n| `length` | `base64` | a bound |\n"), StandardCharsets.UTF_8);
        List<Integer> tallies = new ArrayList<>(HubVectorsTest.TALLIES);
        tallies.set(1, tallies.get(1) + 1);
        Map<String, Integer> asked = new TreeMap<>(HubVectorsTest.ASKED);
        asked.merge("isWritable(byte[])", 1, Integer::sum);
        List<String> failed = new ArrayList<>();
        for (DynamicTest test : HubVectorsTest.tests(dir, HubVectorsTest.COUNTS, tallies, asked)) {
            try {
                test.getExecutable().execute();
            } catch (AssertionError e) {
                failed.add(test.getDisplayName());
            }
        }
        assertEquals(List.of(HubVectorsTest.README, HubVectorsTest.TALLIED, HubVectorsTest.ASKED_AT), failed);
    }

    /**
     * The README's lists are held to the runner's: a writer's reason or a writer's option listed, a sentence of none
     * dropped, a section renamed, a limit, and another default or ceiling of {@code max_length} each give a fault.
     */
    @Test
    void theReadmesListsAreHeldToTheRunners() throws IOException {
        String readme = Files.readString(HubSuite.casesDirectory("ltr8-bytes").resolve("README.md"),
                StandardCharsets.UTF_8);
        assertEquals(List.of(), HubVectorsTest.readme(readme));
        String reasons = "\nNo format of this library has a writer's reason.\n";
        String options = "\nNo option of this library is a writer's.\n";
        String limit = "\nNo refusal of this library is a limit.\n";
        Map<String, String> planted = Map.of(
                "a writer's reason listed", readme.replace(reasons, reasons + "\n| `LENGTH` | `base64` | a reason |\n"),
                "a writer's option listed", readme.replace(options, options + "\n| `length` | `base32` | a bound |\n"),
                "no sentence of no writer's reason", readme.replace(reasons, "\n"),
                "no sentence of no writer's option", readme.replace(options, "\n"),
                "no section of the writer's options", readme.replace("\n## The writer's options\n", "\n## Other\n"),
                "a limit", readme.replace(limit, "\n"),
                "another ceiling", readme.replace("| 16 MiB | 128 MiB |", "| 16 MiB | 64 MiB |"),
                "another default", readme.replace("16 MiB is 16,777,216 octets", "16 MiB is 16,000,000 octets"));
        planted.forEach((what, text) -> {
            assertFalse(text.equals(readme), what + " planted");
            assertFalse(HubVectorsTest.readme(text).isEmpty(), what);
        });
    }

    /**
     * Whole cases planted wrong, judged by the runner through the library: a wrong count, reason, index, octets, text
     * written or verdict each differs, and the right case does not.
     */
    @Test
    void aCasePlantedWrongDiffers() {
        Map<String, Object> max = Map.of("max_length", BigInteger.ONE);
        assertEquals(List.of(), FormatReads.judge(new Case("t.5", "base64", max, "TWE=", null, null,
                new Refusal(null, null, "max_length", false, 2L), null, null)));
        assertFalse(FormatReads.judge(new Case("t.5", "base64", max, "TWE=", null, null,
                new Refusal(null, null, "max_length", false, 3L), null, null)).isEmpty(), "the count of a read");
        assertFalse(FormatReads.judge(new Case("t.5", "base64", Map.of("length", BigInteger.ONE), "TWE=", null, null,
                new Refusal(null, null, "max_length", false, 2L), null, null)).isEmpty(), "the constraint of a read");
        assertEquals(List.of(), FormatReads.judge(new Case("t.6", "base64", null, "TW$=", null, null,
                new Refusal("CHARACTER", 2, null, false), null, null)));
        assertFalse(FormatReads.judge(new Case("t.6", "base64", null, "TW$=", null, null,
                new Refusal("CHARACTER", 1, null, false), null, null)).isEmpty(), "the index");
        assertFalse(FormatReads.judge(new Case("t.6", "base64", null, "TW$=", null, null,
                new Refusal("PADDING", 2, null, false), null, null)).isEmpty(), "the reason");
        assertEquals(List.of(), FormatReads.judge(new Case("t.7", "base64", null, "TWE=", null, null, null, "4d61",
                "TWE=")));
        assertFalse(FormatReads.judge(new Case("t.7", "base64", null, "TWE=", null, null, null, "4d62", "TWE="))
                .isEmpty(), "the octets read");
        assertFalse(FormatReads.judge(new Case("t.7", "base64", null, "TWE=", null, null, null, "4d61", "TWF="))
                .isEmpty(), "the text written of the value read");
        assertEquals(List.of(), FormatReads.judge(new Case("t.8", "base64", max, null, null, "4d61",
                new Refusal(null, null, "max_length", false, 2L), null, null)));
        assertFalse(FormatReads.judge(new Case("t.8", "base64", max, null, null, "4d61",
                new Refusal(null, null, "max_length", false, 1L), null, null)).isEmpty(), "the count of a write");
        assertFalse(FormatReads.judge(new Case("t.8", "base64", max, null, null, "4d61", null, null, "TWE="))
                .isEmpty(), "a write that refuses where the case writes");
        assertFalse(FormatReads.judge(new Case("t.8", "base64", null, null, null, "4d61",
                new Refusal(null, null, "max_length", false, 2L), null, null)).isEmpty(),
                "a write that writes where the case refuses");
        assertTrue(FormatReads.judge(new Case("t.9", "base64", Map.of("length", BigInteger.TWO), null, null, null,
                new Refusal(null, null, null, true), null, null)).size() == 1, "options that build a format");
    }
}
