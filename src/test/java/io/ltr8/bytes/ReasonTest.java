package io.ltr8.bytes;

import static io.ltr8.bytes.BytesEncoding.BASE16;
import static io.ltr8.bytes.BytesEncoding.BASE32;
import static io.ltr8.bytes.BytesEncoding.BASE64;
import static io.ltr8.bytes.BytesEncoding.BASE64URL;
import static io.ltr8.bytes.BytesSyntaxException.Reason.CHARACTER;
import static io.ltr8.bytes.BytesSyntaxException.Reason.DECODER;
import static io.ltr8.bytes.BytesSyntaxException.Reason.LENGTH;
import static io.ltr8.bytes.BytesSyntaxException.Reason.PADDING;
import static io.ltr8.bytes.BytesSyntaxException.Reason.TRAILING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Each reason each encoding gives, with the index it names, read whole and as a range of a larger buffer. */
class ReasonTest {

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(BASE64, "TWE", LENGTH, -1),
                Arguments.of(BASE64, "TWFuT", LENGTH, -1),
                Arguments.of(BASE64, "TW$=", CHARACTER, 2),
                Arguments.of(BASE64, " TWFu", LENGTH, -1),
                Arguments.of(BASE64, "TWFu TWE", CHARACTER, 4),
                Arguments.of(BASE64, "TW\nF", CHARACTER, 2),
                Arguments.of(BASE64, "-_==", CHARACTER, 0),
                Arguments.of(BASE64, "TWé=", CHARACTER, 2),
                // A length counts code points, and an index UTF-16 units: each pair is one character of four.
                Arguments.of(BASE64, "TW😀", LENGTH, -1),
                Arguments.of(BASE64, "T😀Fu", CHARACTER, 1),
                Arguments.of(BASE64, "=A😀", LENGTH, -1),
                Arguments.of(BASE64, "TWE=$$$$", TRAILING, 4),
                Arguments.of(BASE64, "====", PADDING, 0),
                Arguments.of(BASE64, "TWFu====", PADDING, 4),
                Arguments.of(BASE64, "T===", PADDING, 1),
                Arguments.of(BASE64, "T=$$", PADDING, 1),
                Arguments.of(BASE64, "TW=A", PADDING, 2),
                Arguments.of(BASE64, "TW=$", PADDING, 2),
                Arguments.of(BASE64, "TQ==TWFu", TRAILING, 4),
                Arguments.of(BASE64, "TWE=TWFu", TRAILING, 4),
                Arguments.of(BASE64, "TWE====A", TRAILING, 4),
                Arguments.of(BASE64URL, "TWE", LENGTH, -1),
                Arguments.of(BASE64URL, "+/==", CHARACTER, 0),
                Arguments.of(BASE64URL, "-_+=", CHARACTER, 2),
                Arguments.of(BASE64URL, "T===", PADDING, 1),
                Arguments.of(BASE64URL, "-_==-_-_", TRAILING, 4),
                Arguments.of(BASE32, "MY=====", LENGTH, -1),
                Arguments.of(BASE32, "MZXW6Y==", PADDING, 6),
                Arguments.of(BASE32, "M=======", PADDING, 1),
                Arguments.of(BASE32, "========", PADDING, 0),
                Arguments.of(BASE32, "MZXW6YTB========", PADDING, 8),
                Arguments.of(BASE32, "$=======", PADDING, 1),
                Arguments.of(BASE32, "my======", CHARACTER, 0),
                Arguments.of(BASE32, "MZ=W6YTB", CHARACTER, 2),
                Arguments.of(BASE32, "MY======MZXW6YTB", CHARACTER, 2),
                Arguments.of(BASE32, "MZXW6YT1", CHARACTER, 7),
                Arguments.of(BASE32, "MZXW6YTÉ", CHARACTER, 7),
                Arguments.of(BASE32, "MZXW6Y😀", LENGTH, -1),
                Arguments.of(BASE32, "MZXW6YT😀", CHARACTER, 7),
                Arguments.of(BASE16, "abc", LENGTH, -1),
                Arguments.of(BASE16, "zz", CHARACTER, 0),
                Arguments.of(BASE16, "az", CHARACTER, 1),
                Arguments.of(BASE16, "ab==", CHARACTER, 2),
                Arguments.of(BASE16, "ab cd", LENGTH, -1),
                Arguments.of(BASE16, "ab c", CHARACTER, 2),
                Arguments.of(BASE16, "０１", CHARACTER, 0),
                Arguments.of(BASE16, "4d61😀", LENGTH, -1),
                Arguments.of(BASE16, "4😀", CHARACTER, 1));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void eachRefusalNamesItsReasonAndIndex(BytesEncoding encoding, String text, Reason reason, int index) {
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, () -> encoding.parse(text));
        assertEquals(reason, refused.reason());
        assertEquals(index, refused.index());
        assertFalse(encoding.isValid(text));
        assertTrue(encoding.tryParse(text).isEmpty());
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void aRangesRefusalIndexesTheCallersBuffer(BytesEncoding encoding, String text, Reason reason, int index) {
        String buffer = "xyz" + text + "TWFu";
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class,
                () -> encoding.parse(buffer, 3, 3 + text.length()));
        assertEquals(reason, refused.reason());
        assertEquals(index < 0 ? -1 : index + 3, refused.index());
        assertFalse(encoding.isValid(buffer, 3, 3 + text.length()));
        assertTrue(encoding.tryParse(buffer, 3, 3 + text.length()).isEmpty());
    }

    @Test
    void theTableHoldsEveryReasonEachEncodingGives() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            Set<Reason> given = EnumSet.noneOf(Reason.class);
            refusals().map(Arguments::get).filter(a -> a[0] == encoding).forEach(a -> given.add((Reason) a[2]));
            Set<Reason> expected = switch (encoding) {
                case BASE64, BASE64URL -> EnumSet.of(LENGTH, CHARACTER, PADDING, TRAILING);
                case BASE32 -> EnumSet.of(LENGTH, PADDING, CHARACTER);
                case BASE16 -> EnumSet.of(LENGTH, CHARACTER);
            };
            assertEquals(expected, given, encoding::toString);
        }
    }

    /**
     * A base64 text of whole quanta that the JDK's decoder judges is refused for {@code DECODER}, with no cause, and
     * every other is refused by the scanner, with its reason and index: by its length on either side of
     * the threshold, by the kind of sequence, and by the length of the range, not of the buffer that holds it.
     */
    @Test
    void theDecoderReasonIsGivenExactlyWhereTheJdkJudges() {
        for (BytesEncoding encoding : new BytesEncoding[] {BASE64, BASE64URL}) {
            for (int n = JdkBase64.SHORTEST - 5; n <= JdkBase64.SHORTEST + 5; n++) {
                int length = n;
                String text = "A".repeat(length - 4) + "A$AA";
                boolean whole = length % 4 == 0;
                boolean decoded = whole && length >= JdkBase64.SHORTEST;
                Reason scanned = whole ? CHARACTER : LENGTH;
                int at = whole ? length - 3 : -1;
                assertRefused(decoded ? DECODER : scanned, decoded ? -1 : at, () -> encoding.parse(text));
                assertRefused(decoded ? DECODER : scanned, decoded ? -1 : at,
                        () -> encoding.parse(new StringBuilder(text)));
                assertRefused(scanned, at, () -> encoding.parse(CharBuffer.wrap(text)));
                // A range shorter than the threshold in a buffer longer than it, and the reverse.
                String buffer = "TWFuTWFu" + text + "TWFu";
                assertRefused(decoded ? DECODER : scanned, decoded ? -1 : whole ? at + 8 : -1,
                        () -> encoding.parse(buffer, 8, 8 + length));
                assertRefused(decoded ? DECODER : scanned, decoded ? -1 : whole ? at + 8 : -1,
                        () -> encoding.parse(new StringBuilder(buffer), 8, 8 + length));
                assertFalse(encoding.isValid(text));
                assertTrue(encoding.tryParse(text).isEmpty());
                assertTrue(encoding.tryParse(buffer, 8, 8 + length).isEmpty());
            }
        }
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class,
                () -> BASE64.parse("A".repeat(20) + "TW=A"));
        assertEquals(DECODER, refused.reason());
        assertNull(refused.getCause());
    }

    /**
     * A text whose length is whole in UTF-16 units and not in code points is refused for its length, whether the scanner
     * reads it or the JDK's decoder refuses it, by a parse and to a caller's refusal.
     */
    @Test
    void theLengthIsCountedInCodePointsOnEveryPath() {
        assertRefused(LENGTH, -1, () -> BASE16.parse("4d61😀"));
        assertRefused(CHARACTER, 1, () -> BASE16.parse("4😀"));
        String long64 = "A".repeat(JdkBase64.SHORTEST - 2) + "😀";
        String buffer = "xyz" + long64 + "=";
        int to = 3 + long64.length();
        for (BytesEncoding encoding : new BytesEncoding[] {BASE64, BASE64URL}) {
            for (CharSequence whole : new CharSequence[] {long64, new StringBuilder(long64), CharBuffer.wrap(long64)}) {
                assertRefused(LENGTH, -1, () -> encoding.parse(whole));
                assertTrue(encoding.tryParse(whole).isEmpty());
                assertFalse(encoding.isValid(whole));
            }
            for (CharSequence ranged : new CharSequence[] {buffer, new StringBuilder(buffer), CharBuffer.wrap(buffer)}) {
                assertRefused(LENGTH, -1, () -> encoding.parse(ranged, 3, to));
                byte[] destination = new byte[long64.length()];
                assertRefused(LENGTH, -1, () -> Readings.ending(encoding).parse(ranged, 3, to, destination, 0));
                assertEquals(-2 - LENGTH.ordinal(), syntaxOnly(encoding,
                        (text, from, end, refusing, reason, index) -> index - 1 - reason.ordinal())
                        .parse(ranged, 3, to, destination, 0));
            }
        }
        assertRefused(CHARACTER, JdkBase64.SHORTEST - 1, () -> BASE64.parse("A".repeat(JdkBase64.SHORTEST - 1) + "😀"));
    }

    /**
     * The length of a text held as octets is counted in the characters they are the UTF-8 of: whole in octets and not in
     * characters, whole in characters and not in octets, and on both sides of the length the JDK's decoder is given.
     */
    @Test
    void theLengthOfOctetsIsCountedInCodePoints() {
        assertOctetsRefused(BASE64, "éAAA", CHARACTER, 0);
        assertOctetsRefused(BASE64, "AAéA", CHARACTER, 2);
        assertOctetsRefused(BASE64, "éAA", LENGTH, -1);
        assertOctetsRefused(BASE64, "中A", LENGTH, -1);
        assertOctetsRefused(BASE64, "😀", LENGTH, -1);
        assertOctetsRefused(BASE64, "😀AAA", CHARACTER, 0);
        assertOctetsRefused(BASE16, "é", LENGTH, -1);
        assertOctetsRefused(BASE16, "a中", CHARACTER, 1);
        assertOctetsRefused(BASE32, "AAAAAAAé", CHARACTER, 7);
        for (BytesEncoding encoding : new BytesEncoding[] {BASE64, BASE64URL}) {
            // 64 octets and more, whole quanta of them, are the JDK's to judge where they are so many characters too.
            assertOctetsRefused(encoding, "A".repeat(64) + "A$AA", DECODER, -1);
            assertOctetsRefused(encoding, "A".repeat(60) + "éé", LENGTH, -1);
            assertOctetsRefused(encoding, "A".repeat(60) + "😀😀😀😀", DECODER, -1);
            assertOctetsRefused(encoding, "A".repeat(63) + "é", CHARACTER, 63);
            assertOctetsRefused(encoding, "😀".repeat(16), CHARACTER, 0);
            assertOctetsRefused(encoding, "😀".repeat(20), CHARACTER, 0);
            assertOctetsRefused(encoding, "😀".repeat(23), LENGTH, -1);
            assertOctetsRefused(encoding, "😀".repeat(24), DECODER, -1);
        }
    }

    /** Whole and as a range, whose neighbours would join its characters, by a parse and to a caller's refusal. */
    private static void assertOctetsRefused(BytesEncoding encoding, String text, Reason reason, int index) {
        for (String before : new String[] {"", "A😀"}) {
            byte[] octets = (before + text + "é").getBytes(StandardCharsets.UTF_8);
            int from = before.getBytes(StandardCharsets.UTF_8).length;
            int to = octets.length - 2;
            byte[] held = before.isEmpty() ? Arrays.copyOf(octets, to) : octets;
            int at = index < 0 ? -1 : from + index;
            assertRefused(reason, at, () -> encoding.parse(held, from, to));
            byte[] destination = new byte[held.length];
            assertRefused(reason, at, () -> Readings.ending(encoding).parse(held, from, to, destination, 0));
            assertEquals(-2 - reason.ordinal(), syntaxOnly(encoding,
                    (refused, start, end, refusing, why, where) -> where == at ? -2 - why.ordinal() : -1)
                    .parse(held, from, to, destination, 0));
            assertFalse(encoding.isValid(held, from, to));
            assertTrue(encoding.tryParse(held, from, to).isEmpty());
        }
    }

    /**
     * Base32's padding is judged before its characters, so its index may follow characters beyond ASCII, and counts the
     * units of what was read: UTF-16 units of characters, and octets of octets. Every other index is the same in both.
     */
    @Test
    void theIndexOfBase32sPaddingCountsTheUnitsRead() {
        assertRefused(PADDING, 7, () -> BASE32.parse("😀AAAAA=="));
        assertRefused(PADDING, 7, () -> BASE32.parse(CharBuffer.wrap("😀AAAAA==")));
        assertRefused(PADDING, 10, () -> BASE32.parse("xyz😀AAAAA==A", 3, 12));
        assertOctetsRefused(BASE32, "😀AAAAA==", PADDING, 9);
        assertOctetsRefused(BASE32, "éAAAAA==", PADDING, 7);
        assertRefused(PADDING, 6, () -> BASE32.parse("éAAAAA=="));
    }

    static Stream<Arguments> textsTheJdkRefusesAroundTheThreshold() {
        String pairs = "😀".repeat(4);
        return Stream.of(
                // 20 code points in the 24 units the JDK is handed, whatever is wrong first.
                Arguments.of(20, "A".repeat(16) + pairs, CHARACTER, 16),
                Arguments.of(20, pairs + "A".repeat(16), CHARACTER, 0),
                Arguments.of(20, "A".repeat(13) + "=AA" + pairs, PADDING, 13),
                Arguments.of(20, "A".repeat(15) + "=" + pairs, TRAILING, 16),
                Arguments.of(20, "A".repeat(8) + "😀".repeat(12), CHARACTER, 8),
                Arguments.of(23, "A".repeat(22) + "😀", LENGTH, -1),
                Arguments.of(23, "A".repeat(18) + "😀".repeat(5), LENGTH, -1),
                Arguments.of(24, "A".repeat(20) + pairs, DECODER, -1),
                Arguments.of(24, "A".repeat(16) + "😀".repeat(8), DECODER, -1),
                Arguments.of(24, "😀".repeat(24), DECODER, -1),
                Arguments.of(25, "A".repeat(22) + "😀".repeat(3), LENGTH, -1))
                .flatMap(a -> Stream.of(BASE64, BASE64URL).map(
                        encoding -> Arguments.of(encoding, a.get()[0], a.get()[1], a.get()[2], a.get()[3])));
    }

    /**
     * A text the JDK is handed for its length in UTF-16 units is refused for {@code DECODER} only where it is 24 code
     * points or more and whole in them, and otherwise for the scanner's reason at the caller's index, in UTF-16 units:
     * whole, ranged and into an array, which is written neither before the octets nor after them.
     */
    @ParameterizedTest
    @MethodSource("textsTheJdkRefusesAroundTheThreshold")
    void theThresholdOfTheDecoderReasonCountsCodePoints(BytesEncoding encoding, int codePoints, String text,
            Reason reason, int index) {
        assertEquals(codePoints, text.codePointCount(0, text.length()));
        assertTrue(JdkBase64.decodes(encoding, text, 0, text.length()) && text.length() % 4 == 0);
        String buffer = "xyz" + text + "TWFu";
        int count = encoding.count(text, 0, text.length());
        for (CharSequence sequence : new CharSequence[] {text, new StringBuilder(text), buffer,
                new StringBuilder(buffer)}) {
            int from = sequence.length() == text.length() ? 0 : 3;
            int to = from + text.length();
            int at = index < 0 ? -1 : from + index;
            if (from == 0) {
                assertRefused(reason, at, () -> encoding.parse(sequence));
            }
            assertRefused(reason, at, () -> encoding.parse(sequence, from, to));
            assertTrue(encoding.tryParse(sequence, from, to).isEmpty());
            for (int[] room : new int[][] {{0, 0}, {0, 5}, {2, 5}}) {
                byte[] destination = new byte[room[0] + count + room[1]];
                assertRefused(reason, at, () -> Readings.ending(encoding).parse(sequence, from, to, destination,
                        room[0]));
                Object[] handed = new Object[2];
                assertEquals(-7, syntaxOnly(encoding, (refused, start, end, refusing, why, where) -> {
                    handed[0] = why;
                    handed[1] = where;
                    return -7;
                }).parse(sequence, from, to, destination, room[0]));
                assertEquals(reason, handed[0]);
                assertEquals(at, handed[1]);
                for (int i = 0; i < destination.length; i++) {
                    assertTrue(i >= room[0] && i < room[0] + count || destination[i] == 0, "written at " + i);
                }
            }
        }
        // The scanner's own reason, which the text's is wherever it is not the decoder's.
        if (reason != DECODER) {
            assertRefused(reason, index, () -> encoding.parse(CharBuffer.wrap(text)));
        }
    }

    /** The parser of {@code encoding} whose refusal is {@code syntax}, where no option can refuse the text. */
    private static BytesParser<Integer> syntaxOnly(BytesEncoding encoding, BytesRefusal.SyntaxFunction<Integer> syntax) {
        return encoding.parser().reading(Readings.END, BytesRefusal.of(syntax,
                (text, from, to, constraint, count, limit) -> {
                    throw new AssertionError(constraint);
                })).build();
    }

    private static void assertRefused(Reason reason, int index, Executable parse) {
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, parse);
        assertEquals(reason, refused.reason());
        assertEquals(index, refused.index());
        assertNull(refused.getCause());
    }

    @Test
    void theMessageNamesTheEncodingTheIndexAndTheLength() {
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, () -> BASE64.parse("TW\n="));
        assertEquals("expected a base64 character at index 2", refused.getMessage());
        String longText = "A".repeat(44) + "$AAA";
        refused = assertThrows(BytesSyntaxException.class, () -> BASE64.parse(CharBuffer.wrap(longText)));
        assertEquals("expected a base64 character at index 44", refused.getMessage());
        refused = assertThrows(BytesSyntaxException.class, () -> BASE64.parse(longText));
        assertEquals("expected base64, which java.util.Base64 refuses", refused.getMessage());
        assertEquals("expected base32 in a multiple of 8 characters, found 3",
                assertThrows(BytesSyntaxException.class, () -> BASE32.parse("MY=")).getMessage());
        assertEquals("expected base16 in a multiple of 2 characters, found 5",
                assertThrows(BytesSyntaxException.class, () -> BASE16.parse("4d61\uD83D\uDE00")).getMessage());
        assertEquals("padding that cannot end base32 at index 6",
                assertThrows(BytesSyntaxException.class, () -> BASE32.parse("MZXW6Y==")).getMessage());
        assertEquals("expected the end of the base64url after its padding, found more at index 4",
                assertThrows(BytesSyntaxException.class, () -> BASE64URL.parse("-_==-_-_")).getMessage());
    }
}
