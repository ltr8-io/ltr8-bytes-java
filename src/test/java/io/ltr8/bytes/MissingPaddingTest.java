package io.ltr8.bytes;

import static io.ltr8.bytes.BytesSyntaxException.Reason.CHARACTER;
import static io.ltr8.bytes.BytesSyntaxException.Reason.LENGTH;
import static io.ltr8.bytes.BytesSyntaxException.Reason.PADDING;
import static io.ltr8.bytes.BytesSyntaxException.Reason.TRAILING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A parser of base64 or base64url that allows missing padding, and the same parser without the option: every entry
 * point over every holder of a text answers alike, a text is read as its last quantum padded is, and one the option
 * admits is refused without it as {@link BytesEncoding} refuses it. The reason and the index of a refusal are the
 * library's own scan, wherever the JDK's decoder judged the text first.
 */
class MissingPaddingTest {

    /** What a read answers: the octets as hex, or the refusal. */
    private record Outcome(String octets, Reason reason, int index, Constraint constraint) {

        static Outcome read(String hex) {
            return new Outcome(hex, null, -1, null);
        }

        static Outcome refused(Reason reason, int index) {
            return new Outcome(null, reason, index, null);
        }

        boolean admitted() {
            return octets != null;
        }

        Outcome shifted(int by) {
            return index < 0 ? this : new Outcome(octets, reason, index + by, constraint);
        }
    }

    private static BytesFormat lenient(BytesEncoding encoding) {
        return Formats.builder(encoding).allowMissingPadding(true).build();
    }

    /**
     * The texts and answers of ltr8-io/ltr8-bytes#55, without the option and with it. The last, RFC 9651's working
     * group's "partially padded", sets bits beyond its last octet, which are read and written as zeros.
     */
    static Stream<Arguments> theIssuesCases() {
        Outcome length = Outcome.refused(LENGTH, -1);
        return Stream.of(
                Arguments.of("TWE", length, Outcome.read("4d61"), "TWE="),
                Arguments.of("TQ", length, Outcome.read("4d"), "TQ=="),
                Arguments.of("TQ=", length, Outcome.read("4d"), "TQ=="),
                Arguments.of("T", length, length, null),
                Arguments.of("TWFuT", length, length, null),
                Arguments.of("TWFuT=", length, Outcome.refused(PADDING, 5), null),
                Arguments.of("TQ===", length, Outcome.refused(TRAILING, 4), null),
                Arguments.of("TWE==", length, Outcome.refused(TRAILING, 4), null),
                Arguments.of("aGVsbG8", length, Outcome.read("68656c6c6f"), "aGVsbG8="),
                Arguments.of("uuueGVsbG8=", length, Outcome.read(HexFormat.of().formatHex(
                        Base64.getDecoder().decode("uuueGVsbG8=="))), "uuueGVsbGw=="))
                .flatMap(a -> Stream.of(BytesEncoding.BASE64, BytesEncoding.BASE64URL).map(encoding -> Arguments.of(
                        encoding, a.get()[0], a.get()[1], a.get()[2], a.get()[3])));
    }

    @ParameterizedTest
    @MethodSource("theIssuesCases")
    void theIssuesCasesAreAnsweredAsItProposes(BytesEncoding encoding, String text, Outcome without, Outcome with,
            String written) {
        assertEveryEntryPoint(Formats.builder(encoding).build(), text, without);
        assertEveryEntryPoint(Formats.builder(encoding).allowMissingPadding(false).build(), text, without);
        assertEquals(without, outcome(() -> Formats.of(encoding).readBytes(text)), text);
        assertEveryEntryPoint(lenient(encoding), text, with);
        if (written != null) {
            assertEquals(written, Formats.text(encoding, lenient(encoding).readBytes(text)));
        }
    }

    /**
     * Every text of up to five characters drawn from two of the alphabet, {@code =}, a character outside it and two
     * beyond ASCII, alone and after the 20, 24, 60 and 64 characters about where the JDK's decoder is given a
     * {@code String} or octets. Under the option each is answered as its last quantum padded is, by the parser without
     * it, and a text of 4n + 1 characters that ends in no {@code =} for its length; without it, as by
     * {@link BytesEncoding}.
     */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void everyShortTextReadsAsItsLastQuantumPadded(BytesEncoding encoding) {
        String[] symbols = {"A", "Q", "=", "$", "é", "\uD83D\uDE00"};
        BytesFormat lenient = lenient(encoding);
        BytesFormat strict = Formats.builder(encoding).build();
        int asked = 0;
        for (String filler : new String[] {"", "A".repeat(20), "A".repeat(24), "A".repeat(60), "A".repeat(64)}) {
            int longest = filler.isEmpty() ? 5 : 4;
            for (String tail : texts(symbols, longest)) {
                for (String text : filler.isEmpty() ? List.of(tail) : List.of(filler + tail, tail + filler)) {
                    assertEveryEntryPoint(lenient, text, padded(encoding, text));
                    assertEveryEntryPoint(strict, text,
                            outcome(() -> Formats.of(encoding).readBytes(CharBuffer.wrap(text))));
                    asked++;
                }
            }
        }
        assertEquals(21_771, asked);
    }

    /**
     * The answer the option gives, from the parser without it: the text's last quantum completed with {@code =} and
     * read, scanned, as a {@code CharBuffer}. A text of 4n + 1 characters that ends in no {@code =} is refused for its
     * length first. The octets are the JDK's too, which shares no code with the scanner.
     */
    private static Outcome padded(BytesEncoding encoding, String text) {
        int characters = text.codePointCount(0, text.length());
        if (characters % 4 == 1 && !text.endsWith("=")) {
            return Outcome.refused(LENGTH, -1);
        }
        String completed = text + "=".repeat((4 - characters % 4) % 4);
        Outcome read = outcome(() -> Formats.of(encoding).readBytes(CharBuffer.wrap(completed)));
        assertTrue(read.index < text.length(), () -> "refused within the padding added to " + text);
        if (read.admitted()) {
            Base64.Decoder jdk = encoding == BytesEncoding.BASE64 ? Base64.getDecoder() : Base64.getUrlDecoder();
            assertEquals(HexFormat.of().formatHex(jdk.decode(completed)), read.octets, text);
        }
        return read;
    }

    /** Every text of up to {@code longest} of the symbols, the empty one among them. */
    private static List<String> texts(String[] symbols, int longest) {
        List<String> texts = new ArrayList<>(List.of(""));
        List<String> last = List.of("");
        for (int length = 1; length <= longest; length++) {
            List<String> next = new ArrayList<>();
            for (String before : last) {
                for (String symbol : symbols) {
                    next.add(before + symbol);
                }
            }
            texts.addAll(next);
            last = next;
        }
        return texts;
    }

    /**
     * The texts of ltr8-io/ltr8-bytes#54, just under and at the 24 characters from which a {@code String} or a
     * {@code StringBuilder} is the JDK's to decode, and at the 64 octets from which octets are: each holder of the
     * text gives the scanner's reason and index, a range's into the caller's buffer.
     */
    static Stream<Arguments> textsAboutTheThresholds() {
        String a23 = "A".repeat(23);
        return Stream.of(
                Arguments.of(a23 + "!", CHARACTER, 23),
                Arguments.of("!" + a23, CHARACTER, 0),
                Arguments.of("AAAAAA==" + "A".repeat(16), TRAILING, 8),
                Arguments.of("A".repeat(20) + "=AAA", PADDING, 20),
                Arguments.of("A".repeat(19) + "!", CHARACTER, 19),
                Arguments.of("A".repeat(17) + "=AA", PADDING, 17),
                Arguments.of("A".repeat(21) + "=AA", PADDING, 21),
                Arguments.of("A".repeat(18) + "==AAAA", TRAILING, 20),
                Arguments.of("A".repeat(25), LENGTH, -1),
                Arguments.of("A".repeat(63) + "!", CHARACTER, 63),
                Arguments.of("A".repeat(60) + "!AAA", CHARACTER, 60),
                Arguments.of("A".repeat(62) + "==", null, -1),
                Arguments.of("A".repeat(60) + "=AAA", PADDING, 60),
                Arguments.of("A".repeat(58) + "==AAAA", TRAILING, 60),
                Arguments.of("A".repeat(64) + "A=AA", PADDING, 65),
                Arguments.of("A".repeat(64) + "AA=A", PADDING, 66),
                Arguments.of("AAA=" + "A".repeat(64), TRAILING, 4),
                Arguments.of("A".repeat(67) + "\uD83D\uDE00", CHARACTER, 67))
                .flatMap(a -> Stream.of(BytesEncoding.BASE64, BytesEncoding.BASE64URL).map(encoding -> Arguments.of(
                        encoding, a.get()[0], a.get()[1], a.get()[2])));
    }

    @ParameterizedTest
    @MethodSource("textsAboutTheThresholds")
    void theReasonAndTheIndexDoNotTurnOnWhatHoldsTheText(BytesEncoding encoding, String text, Reason reason,
            int index) {
        Outcome expected = reason == null ? Outcome.read(HexFormat.of().formatHex(new byte[46]))
                : Outcome.refused(reason, index);
        assertEveryEntryPoint(Formats.builder(encoding).build(), text, expected);
        assertEveryEntryPoint(lenient(encoding), text, expected);
        assertEquals(expected, outcome(() -> Formats.of(encoding).readBytes(text)));
        assertEquals(expected, outcome(() -> Formats.of(encoding).readBytes(new StringBuilder(text))));
        assertEquals(expected, outcome(() -> Formats.of(encoding).readBytes(CharBuffer.wrap(text))));
    }

    /**
     * Every entry point of {@code parser} over every holder of {@code text}: a {@code String}, a {@code StringBuilder}
     * and a {@code CharBuffer}, each whole and as a range of a larger buffer, and its UTF-8 octets where it has them,
     * whole and ranged; {@code readBytes}, {@code tryReadBytes}, {@code isValid}, the read into the caller's array, sized by
     * the parser's {@code count}, and a parser whose refusal is the caller's.
     */
    private static void assertEveryEntryPoint(BytesFormat parser, String text, Outcome expected) {
        String before = "x=";
        String buffer = before + text + "=A";
        int from = before.length();
        int to = from + text.length();
        boolean admitted = expected.admitted();
        String[] told = {null};
        BytesFormat recording = Readings.refusing(parser, new ReadRefusal() {
            @Override
            public RuntimeException syntax(CharSequence sequence, int start, int end, BytesFormat format,
                    Reason reason, int index) {
                told[0] = reason + " " + index;
                return Readings.ANSWERED;
            }

            @Override
            public RuntimeException length(CharSequence sequence, int start, int end, BytesFormat format,
                    Constraint constraint, long count, long bound) {
                told[0] = constraint + " " + count;
                return Readings.ANSWERED;
            }
        });
        BytesValue<String> read = (octets, start, end) -> "read";
        for (CharSequence whole : List.<CharSequence>of(text, new StringBuilder(text), CharBuffer.wrap(text))) {
            assertEquals(expected, outcome(() -> parser.readBytes(whole)), () -> describe(parser, whole, text));
            assertEquals(admitted, parser.tryReadBytes(whole).isPresent(), text);
            assertEquals(admitted, parser.isValid(whole), text);
        }
        for (CharSequence ranged : List.<CharSequence>of(buffer, new StringBuilder(buffer), CharBuffer.wrap(buffer))) {
            Outcome shifted = expected.shifted(from);
            assertEquals(shifted, outcome(() -> parser.readBytes(ranged, from, to)), () -> describe(parser, ranged, text));
            assertEquals(admitted, parser.tryReadBytes(ranged, from, to).isPresent(), text);
            assertEquals(admitted, parser.isValid(ranged, from, to), text);
            int count = parser.count(ranged, from, to);
            if (admitted) {
                assertEquals(expected.octets.length() / 2, count, text);
                byte[] destination = new byte[count + 3];
                assertEquals(3 + count, parser.read(destination, 3, ranged, from, to), text);
                assertEquals(expected.octets, HexFormat.of().formatHex(destination, 3, destination.length), text);
            } else {
                byte[] destination = new byte[Math.max(count, 0) + 3];
                assertEquals(shifted, outcome(() -> {
                    parser.read(destination, 3, ranged, from, to);
                    return new byte[0];
                }), text);
            }
            assertEquals(admitted ? "read" : shifted.reason + " " + shifted.index,
                    answer(() -> recording.readValue(ranged, from, to, read), told), text);
        }
        if (StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            byte[] octets = text.getBytes(StandardCharsets.UTF_8);
            byte[] octetsBuffer = buffer.getBytes(StandardCharsets.UTF_8);
            int octetsFrom = before.length();
            int octetsTo = octetsFrom + octets.length;
            Outcome ofOctets = expected.index < 0 ? expected : Outcome.refused(expected.reason,
                    text.substring(0, expected.index).getBytes(StandardCharsets.UTF_8).length);
            assertEquals(ofOctets, outcome(() -> parser.readBytes(octets, 0, octets.length)), text);
            assertEquals(ofOctets.shifted(octetsFrom), outcome(() -> parser.readBytes(octetsBuffer, octetsFrom, octetsTo)),
                    text);
            assertEquals(admitted, parser.tryReadBytes(octets, 0, octets.length).isPresent(), text);
            assertEquals(admitted, parser.isValid(octetsBuffer, octetsFrom, octetsTo), text);
            int count = parser.count(octetsBuffer, octetsFrom, octetsTo);
            if (admitted) {
                assertEquals(count, parser.count(text, 0, text.length()), text);
                byte[] destination = new byte[count];
                assertEquals(count, parser.read(destination, 0, octetsBuffer, octetsFrom, octetsTo), text);
                assertEquals(expected.octets, HexFormat.of().formatHex(destination), text);
            }
            Outcome shifted = ofOctets.shifted(octetsFrom);
            assertEquals(admitted ? "read" : shifted.reason + " " + shifted.index,
                    answer(() -> recording.readValue(octetsBuffer, octetsFrom, octetsTo, read), told), text);
        }
    }

    /** What {@code read} answers, or what its refusal recorded in {@code told} where it refused. */
    private static String answer(Supplier<String> read, String[] told) {
        try {
            return read.get();
        } catch (RuntimeException e) {
            if (e != Readings.ANSWERED) {
                throw e;
            }
            return told[0];
        }
    }

    private static String describe(BytesFormat parser, CharSequence holder, String text) {
        return parser.encoding() + (parser.allowMissingPadding() ? " allowing missing padding, " : ", ")
                + holder.getClass().getSimpleName() + " \"" + text + "\"";
    }

    private static Outcome outcome(Supplier<byte[]> parse) {
        try {
            return Outcome.read(HexFormat.of().formatHex(parse.get()));
        } catch (BytesSyntaxException e) {
            assertNull(e.getCause());
            return Outcome.refused(e.reason(), e.index());
        } catch (BytesConstraintException e) {
            return new Outcome(null, null, -1, e.constraint());
        }
    }

    /** The options count the octets from the text's code points less the {@code =} that end it, as without it. */
    @Test
    void theOptionsCountTheOctetsAsWithoutTheOption() {
        BytesFormat one = Formats.builder(BytesEncoding.BASE64).allowMissingPadding(true).length(1).build();
        assertEquals("4d", HexFormat.of().formatHex(one.readBytes("TQ")));
        assertEquals("4d", HexFormat.of().formatHex(one.readBytes("TQ=")));
        assertConstraint(Constraint.LENGTH, 2, () -> one.readBytes("TWE"));
        assertConstraint(Constraint.LENGTH, 3, () -> one.readBytes("TWFuT"));
        assertFalse(one.isValid("TWE"));
        assertTrue(one.tryReadBytes("TWE").isEmpty());
        BytesFormat three = Formats.builder(BytesEncoding.BASE64).allowMissingPadding(true).length(3).build();
        assertEquals(LENGTH, assertThrows(BytesSyntaxException.class, () -> three.readBytes("TWFuT")).reason());
        assertEquals(PADDING, assertThrows(BytesSyntaxException.class, () -> three.readBytes("TWFuT=")).reason());
        BytesFormat two = Formats.builder(BytesEncoding.BASE64).allowMissingPadding(true).minLength(2).build();
        assertConstraint(Constraint.MIN_LENGTH, 1, () -> two.readBytes("TQ="));
        assertEquals("4d61", HexFormat.of().formatHex(two.readBytes("TWE")));
        BytesFormat most = Formats.builder(BytesEncoding.BASE64URL).allowMissingPadding(true).maxLength(4).build();
        assertConstraint(Constraint.MAX_LENGTH, 5, () -> most.readBytes("TWFuTWE"));
        assertEquals("4d616e4d", HexFormat.of().formatHex(most.readBytes("TWFuTQ")));
    }

    private static void assertConstraint(Constraint constraint, int count, Runnable parse) {
        BytesConstraintException refused = assertThrows(BytesConstraintException.class, parse::run);
        assertEquals(constraint, refused.constraint());
        assertEquals(count, refused.count());
    }

    @Test
    void theCountOfAParserIsTheEncodingsButUnderTheOption() {
        BytesFormat lenient = lenient(BytesEncoding.BASE64);
        for (String text : List.of("", "TWFu", "TQ==", "TWE=", "T$==", "TWFu====", "TW=A")) {
            assertEquals(BytesEncoding.BASE64.count(text, 0, text.length()), lenient.count(text, 0, text.length()),
                    text);
            assertEquals(BytesEncoding.BASE64.count(text, 0, text.length()),
                    Formats.builder(BytesEncoding.BASE64).build().count(text, 0, text.length()), text);
        }
        assertEquals(1, lenient.count("TQ", 0, 2));
        assertEquals(1, lenient.count("<TQ=>", 1, 4));
        assertEquals(2, lenient.count("TWE", 0, 3));
        assertEquals(4, lenient.count("TWFuTQ", 0, 6));
        assertEquals(-1, lenient.count("T", 0, 1));
        assertEquals(-1, lenient.count("TWFuT", 0, 5));
        assertEquals(-1, lenient.count("TWFuT=", 0, 6));
        assertEquals(2, lenient.count("TQ===", 0, 5), "a count is not a verdict");
        assertEquals(1, lenient.count("TQ".getBytes(StandardCharsets.US_ASCII), 0, 2));
        assertEquals(-1, Formats.builder(BytesEncoding.BASE64).build().count("TQ", 0, 2));
        assertEquals(-1, BytesEncoding.BASE64.count("TQ", 0, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> lenient.count("TQ", 1, 3));
        assertThrows(NullPointerException.class, () -> lenient.count((CharSequence) null, 0, 0));
    }

    @Test
    void theOptionIsOffUnlessSetAndIsBase64sAlone() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            assertFalse(Formats.builder(encoding).build().allowMissingPadding());
            assertFalse(ConfigurableParserTest.readyMade(encoding).allowMissingPadding());
            assertFalse(Formats.builder(encoding).allowMissingPadding(false).build().allowMissingPadding());
            if (encoding.quantum == 4) {
                assertTrue(lenient(encoding).allowMissingPadding());
                assertTrue(Formats.builder(encoding).allowMissingPadding(true).readRefusal(ReadRefusal.throwing())
                        .build().allowMissingPadding(), "a refusal given keeps the option");
                assertFalse(Formats.builder(encoding).allowMissingPadding(true).allowMissingPadding(false).build()
                        .allowMissingPadding(), "the option given twice is the second");
            } else {
                IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
                        () -> Formats.builder(encoding).allowMissingPadding(true).build());
                assertEquals("allowMissingPadding is an option of base64 and base64url, and " + encoding.label
                        + " does not take it", refused.getMessage());
            }
        }
    }

    /**
     * A text the JDK decodes is read once; a text it refuses is read again for its reason and index by a
     * {@code parse}, and by nothing else. A sequence that counts its reads stands for the scanned text here, since a
     * {@code String} cannot be counted: {@code tryReadBytes} and {@code isValid} read a refused text once, to the fault,
     * and {@code parse} reads it again.
     */
    @Test
    void onlyAParseReadsARefusedTextAgain() {
        for (BytesFormat parser : List.of(Formats.of(BytesEncoding.BASE64), lenient(BytesEncoding.BASE64))) {
            String text = "TWFu".repeat(250) + "TW$u";
            Counting counting = new Counting(text);
            assertTrue(parser.tryReadBytes(counting).isEmpty());
            assertTrue(counting.reads <= text.length(), counting.reads + " reads");
            counting.reads = 0;
            assertFalse(parser.isValid(counting));
            assertTrue(counting.reads <= text.length(), counting.reads + " reads");
            counting.reads = 0;
            assertThrows(BytesSyntaxException.class, () -> parser.readBytes(counting));
            assertTrue(counting.reads > 2 * text.length(), counting.reads + " reads");
        }
    }

    /**
     * A long run of {@code =} is read no further than the option needs: two of them are counted, and the text is read
     * through only by a {@code parse}, for the count of octets its refusal states, as without the option. Each text
     * holds 1,000,002 characters, and {@code maxLength(16)} refuses it.
     */
    @ParameterizedTest(name = "{0}, allowMissingPadding {1}, {2}")
    @MethodSource("longRuns")
    void aLongRunOfPaddingIsNotReadToCountIt(BytesEncoding encoding, boolean allow, String shape, int count,
            int isValid, int tryParse, int parse) {
        String text = shape.equals("A and a run of =") ? "A" + "=".repeat(1_000_001) : "A".repeat(1_000_002);
        BytesFormat parser = Formats.builder(encoding).allowMissingPadding(allow).maxLength(16).build();
        Counting counting = new Counting(text);
        parser.count(counting, 0, text.length());
        int counted = counting.reads;
        counting.reads = 0;
        parser.isValid(counting);
        int validated = counting.reads;
        counting.reads = 0;
        parser.tryReadBytes(counting);
        int tried = counting.reads;
        counting.reads = 0;
        assertThrows(BytesParserException.class, () -> parser.readBytes(counting));
        assertEquals(List.of(count, isValid, tryParse, parse), List.of(counted, validated, tried, counting.reads));
    }

    static Stream<Arguments> longRuns() {
        List<Arguments> runs = new ArrayList<>();
        for (BytesEncoding encoding : List.of(BytesEncoding.BASE64, BytesEncoding.BASE64URL)) {
            runs.add(Arguments.of(encoding, false, "A and a run of =", 0, 0, 0, 1_000_003));
            runs.add(Arguments.of(encoding, true, "A and a run of =", 2, 2, 2, 1_000_005));
            runs.add(Arguments.of(encoding, false, "no =", 0, 0, 0, 1_000_003));
            runs.add(Arguments.of(encoding, true, "no =", 1, 1, 1, 1_000_004));
        }
        return runs.stream();
    }

    /** A {@code CharSequence} that counts the characters read from it. */
    private static final class Counting implements CharSequence {

        private final String text;
        int reads;

        Counting(String text) {
            this.text = text;
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public char charAt(int index) {
            reads++;
            return text.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            throw new AssertionError("a read takes no subsequence");
        }

        @Override
        public String toString() {
            throw new AssertionError("a read takes no copy");
        }
    }
}
