package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The parse into the caller's array with the caller's refusal: what each method of the refusal is handed and when,
 * that its answer is the parse's, that a short array is refused before anything is written, and that the room a long
 * one has about the octets is left as it was. That every verdict agrees with {@code parse} is
 * {@link InputAgreementTest}'s.
 */
class CallerRefusalTest {

    private static final BytesParser FOUR = BytesEncoding.BASE16.parser().maxLength(4).build();

    /** {@code of} answers each kind of refusal with its own function, the JDK decoder's with the syntax one. */
    @Test
    void ofRoutesEachKindToItsOwnFunction() {
        BytesRefusal routed = BytesRefusal.of((text, from, to, encoding, reason, index) -> -100 - reason.ordinal(),
                (text, from, to, constraint, count, limit) -> -200 - constraint.ordinal());
        byte[] destination = new byte[8];
        assertEquals(-100 - Reason.CHARACTER.ordinal(), FOUR.parse("zz", 0, 2, destination, 0, routed));
        assertEquals(-100 - Reason.LENGTH.ordinal(), FOUR.parse("abc", 0, 3, destination, 0, routed));
        assertEquals(3, FOUR.parse("ab", 0, 2, destination, 2, routed));
        assertEquals(-200 - Constraint.MAX_LENGTH.ordinal(), FOUR.parse("aabbccddee", 0, 10, destination, 0, routed));
        String decoded = "A".repeat(40) + "A$AA";
        assertEquals(-100 - Reason.DECODER.ordinal(),
                BytesEncoding.BASE64.parse(decoded, 0, decoded.length(), new byte[33], 0, routed));
    }

    /** Every parser has a limit, and a refusal made by {@code of} answers a text past it as it says, never throwing. */
    @Test
    void aRefusalMadeByOfNeverThrowsForALongText() {
        BytesRefusal never = BytesRefusal.of((text, from, to, encoding, reason, index) -> -1,
                (text, from, to, constraint, count, limit) -> -2);
        String past = "ab".repeat((16 << 20) + 1);
        byte[] octets = past.getBytes(StandardCharsets.US_ASCII);
        assertEquals(-2, BytesEncoding.BASE16.parse(past, 0, past.length(), new byte[0], 0, never));
        assertEquals(-2, BytesEncoding.BASE16.parse(octets, 0, octets.length, new byte[0], 0, never));
        assertEquals(-2, BytesEncoding.BASE64.parse(past, 0, past.length(), new byte[0], 0, never));
    }

    /** The JDK's refusal reaches the caller as {@code DECODER} at -1, by {@code decoder} where it overrides it. */
    @Test
    void theDecodersRefusalIsDecoderAtNoIndex() {
        String text = "A".repeat(40) + "A$AA";
        byte[] octets = text.getBytes(StandardCharsets.US_ASCII);
        BytesRefusal lambda = BytesRefusal.of(
                (sequence, from, to, encoding, reason, index) -> reason == Reason.DECODER ? index : 0,
                (sequence, from, to, constraint, count, limit) -> {
                    throw new AssertionError(constraint);
                });
        byte[] destination = new byte[33];
        assertEquals(-1, BytesEncoding.BASE64.parse(text, 0, text.length(), destination, 0, lambda));
        BytesRefusal cause = new BytesRefusal() {
            @Override
            public int syntax(CharSequence sequence, int from, int to, BytesEncoding encoding, Reason reason,
                    int index) {
                throw new AssertionError(reason);
            }

            @Override
            public int decoder(CharSequence sequence, int from, int to, BytesEncoding encoding) {
                return -7;
            }

            @Override
            public int constraint(CharSequence sequence, int from, int to, Constraint constraint, int count,
                    long limit) {
                throw new AssertionError(constraint);
            }
        };
        assertEquals(-7, BytesEncoding.BASE64.parse(text, 0, text.length(), destination, 0, cause));
        String longer = "A".repeat(JdkBase64.SHORTEST_OCTETS) + "A$AA";
        byte[] longOctets = longer.getBytes(StandardCharsets.US_ASCII);
        assertEquals(-7, BytesEncoding.BASE64.parse(longOctets, 0, longOctets.length, new byte[99], 0, cause));
        assertEquals(0, BytesEncoding.BASE64.parse(octets, 0, octets.length, destination, 0, lambda),
                "octets this short are scanned, and refused for the character");
    }

    @Test
    void aRefusalsAnswerIsTheResultAndIsNotJudged() {
        BytesRefusal answering = new BytesRefusal() {
            @Override
            public int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
                return 42;
            }

            @Override
            public int constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit) {
                return 43;
            }
        };
        assertEquals(42, FOUR.parse("zz", 0, 2, new byte[1], 0, answering));
        assertEquals(43, FOUR.parse("aabbccddee", 0, 10, new byte[0], 0, answering));
        assertEquals(42, FOUR.parse("zz".getBytes(StandardCharsets.US_ASCII), 0, 2, new byte[1], 0, answering));
    }

    /** A constraint refusal is handed the count and the option, and nothing has been written for it. */
    @Test
    void aConstraintRefusalIsHandedTheCountAndTheLimitBeforeAnythingIsWritten() {
        BytesParser parser = BytesEncoding.BASE64.parser().minLength(4).build();
        byte[] destination = {9, 9, 9, 9};
        int[] handed = new int[3];
        BytesRefusal recording = new BytesRefusal() {
            @Override
            public int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
                throw new AssertionError(reason);
            }

            @Override
            public int constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit) {
                handed[0] = constraint.ordinal();
                handed[1] = count;
                handed[2] = (int) limit;
                assertEquals("TWFu", text.subSequence(from, to).toString());
                return BytesEncoding.BASE64.parse(text, from, to, destination, 0, BytesRefusal.throwing());
            }
        };
        assertEquals(3, parser.parse("<TWFu>", 1, 5, destination, 0, recording));
        assertArrayEquals(new int[] {Constraint.MIN_LENGTH.ordinal(), 3, 4}, handed);
        assertArrayEquals(new byte[] {'M', 'a', 'n', 9}, destination, "the refusal accepted, reading them itself");
    }

    /** Over octets, a refusal is handed a view whose every character is the octet at the same index. */
    @Test
    void aRefusalOverOctetsIsHandedTheOctetsAsText() {
        byte[] text = "<TWé=>".getBytes(StandardCharsets.ISO_8859_1);
        StringBuilder handed = new StringBuilder();
        BytesRefusal recording = BytesRefusal.of((sequence, from, to, encoding, reason, index) -> {
            handed.append(sequence.length()).append(' ').append(sequence.subSequence(from, to)).append(' ')
                    .append(reason).append(' ').append(index).append(' ').append(sequence.charAt(index));
            return -1;
        }, (sequence, from, to, constraint, count, limit) -> {
            throw new AssertionError(constraint);
        });
        assertEquals(-1, BytesEncoding.BASE64.parse(text, 1, 5, new byte[2], 0, recording));
        assertEquals("6 TWé= CHARACTER 3 é", handed.toString());
    }

    /** The options, then the length, then the room in the array; nothing is written when the room is short. */
    @Test
    void aShortArrayIsRefusedBeforeAnythingIsWritten() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            byte[] octets = new byte[100];
            Arrays.fill(octets, (byte) 7);
            String text = encoding.text(octets);
            byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
            for (int[] room : new int[][] {{99, 0}, {100, 1}, {0, 0}, {100, -1}}) {
                byte[] destination = new byte[room[0]];
                assertThrows(IndexOutOfBoundsException.class, () -> encoding.parse(text, 0, text.length(),
                        destination, room[1], BytesRefusal.throwing()), encoding::toString);
                assertThrows(IndexOutOfBoundsException.class, () -> encoding.parse(ascii, 0, ascii.length,
                        destination, room[1], BytesRefusal.throwing()), encoding::toString);
                assertArrayEquals(new byte[room[0]], destination, encoding::toString);
            }
            byte[] none = new byte[0];
            assertEquals(Reason.LENGTH, assertThrows(BytesSyntaxException.class, () -> encoding.parse(
                    text + "A", 0, text.length() + 1, none, 0, BytesRefusal.throwing())).reason());
            assertThrows(BytesConstraintException.class, () -> encoding.parser().maxLength(99).build().parse(text, 0,
                    text.length(), none, 0, BytesRefusal.throwing()));
        }
    }

    /**
     * A parse writes nothing before its octets or after them, of a text it reads and of one it refuses at its last
     * character, from text and from octets. The counts put a text on both sides of {@link JdkBase64}'s thresholds, and
     * the rounds are enough for HotSpot to compile the JDK's decoder, whose vector code writes many octets at once, as
     * many as that machine's vectors hold. The counts are taken by their remainder by 3, which is base64's padding: the
     * octets of the last quantum are what such a write can overrun.
     */
    @ParameterizedTest(name = "{0}, counts of remainder {1} by 3")
    @MethodSource("encodingsByRemainder")
    void theRoomAboutTheOctetsIsLeftAsItWas(BytesEncoding encoding, int remainder) {
        Random random = new Random(encoding.ordinal() + 83);
        for (int round = 0; round < 100; round++) {
            for (int count = remainder; count <= 2 * JdkBase64.SHORTEST_OCTETS; count += 3) {
                byte[] octets = new byte[count];
                random.nextBytes(octets);
                String text = encoding.text(octets);
                // A stray octet can equal one filler, and not a different one in every round.
                byte filler = (byte) (0x5A + round);
                assertRoomLeft(encoding, text, octets, filler);
                if (count > 0) {
                    int padding = text.indexOf('=');
                    int last = (padding < 0 ? text.length() : padding) - 1;
                    assertRoomLeft(encoding, text.substring(0, last) + "$" + text.substring(last + 1), null, filler);
                }
            }
        }
    }

    static Stream<Arguments> encodingsByRemainder() {
        return Stream.of(BytesEncoding.values())
                .flatMap(encoding -> Stream.of(0, 1, 2).map(remainder -> Arguments.of(encoding, remainder)));
    }

    /** Every read of {@code text}, which spells {@code octets}, or is refused where they are null. */
    private static void assertRoomLeft(BytesEncoding encoding, String text, byte[] octets, byte filler) {
        BytesRefusal refusal = BytesRefusal.of((sequence, from, to, refusing, reason, index) -> -1,
                (sequence, from, to, constraint, count, limit) -> -1);
        int count = encoding.count(text, 0, text.length());
        String buffer = "x=" + text + ";";
        for (int offset : new int[] {0, 3}) {
            for (CharSequence sequence : List.of(text, new StringBuilder(text), CharBuffer.wrap(text), buffer,
                    new StringBuilder(buffer), CharBuffer.wrap(buffer))) {
                int from = sequence.length() == text.length() ? 0 : 2;
                byte[] destination = filled(offset + count, filler);
                int end = encoding.parse(sequence, from, from + text.length(), destination, offset, refusal);
                assertRoomLeft(text, octets, count, offset, end, destination, filler);
            }
            for (String held : List.of(text, buffer)) {
                int from = held.length() == text.length() ? 0 : 2;
                byte[] destination = filled(offset + count, filler);
                int end = encoding.parse(held.getBytes(StandardCharsets.US_ASCII), from, from + text.length(),
                        destination, offset, refusal);
                assertRoomLeft(text, octets, count, offset, end, destination, filler);
            }
        }
    }

    /** An array of {@code filler}, with room after {@code end} for more than any vector holds. */
    private static byte[] filled(int end, byte filler) {
        byte[] destination = new byte[end + 100];
        Arrays.fill(destination, filler);
        return destination;
    }

    private static void assertRoomLeft(String text, byte[] octets, int count, int offset, int end,
            byte[] destination, byte filler) {
        byte[] expected = filled(offset + count, filler);
        if (octets == null) {
            assertEquals(-1, end);
            // A refused text may leave some of its octets written, where they would have stood.
            System.arraycopy(destination, offset, expected, offset, count);
        } else {
            assertEquals(offset + count, end);
            System.arraycopy(octets, 0, expected, offset, count);
        }
        assertArrayEquals(expected, destination, () -> text + " from offset " + offset);
    }

    @Test
    void aNullArgumentIsRefusedWhateverTheText() {
        BytesRefusal throwing = BytesRefusal.throwing();
        byte[] destination = new byte[3];
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> BytesParser.BASE64.parse((CharSequence) null, 0, 0, destination, 0, throwing)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> BytesEncoding.BASE64.parse((byte[]) null, 0, 0, destination, 0, throwing)).getMessage());
        assertEquals("destination", assertThrows(NullPointerException.class,
                () -> BytesParser.BASE64.parse("TWFu", 0, 4, null, 0, throwing)).getMessage());
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> BytesParser.BASE16.parse("zz", 0, 2, destination, 0, null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> BytesEncoding.BASE16.count((byte[]) null, 0, 0)).getMessage());
        assertThrows(IndexOutOfBoundsException.class,
                () -> BytesParser.BASE64.parse("TWFu", 0, 5, destination, 0, throwing));
        assertThrows(IndexOutOfBoundsException.class, () -> BytesEncoding.BASE64.count(new byte[4], 2, 1));
    }

    @Test
    void theThrowingRefusalIsOneInstance() {
        assertSame(BytesRefusal.throwing(), BytesRefusal.throwing());
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, () -> BytesRefusal.throwing()
                .syntax("<zz>", 1, 3, BytesEncoding.BASE16, Reason.CHARACTER, 1));
        assertEquals(assertThrows(BytesSyntaxException.class, () -> BytesEncoding.BASE16.parse("<zz>", 1, 3))
                .getMessage(), refused.getMessage());
    }

    @Test
    void theCountIsKnownFromTheLengthAndPadding() {
        assertEquals(3, BytesEncoding.BASE64.count("TWFu", 0, 4));
        assertEquals(1, BytesEncoding.BASE64.count("<TQ==>", 1, 5));
        assertEquals(1, BytesEncoding.BASE64.count("T$==", 0, 4), "a count is not a verdict");
        assertEquals(-1, BytesEncoding.BASE64.count("TWF", 0, 3));
        assertEquals(-1, BytesEncoding.BASE32.count("MZXW6Y==", 0, 8));
        assertEquals(3, BytesEncoding.BASE32.count("MZXW6===".getBytes(StandardCharsets.US_ASCII), 0, 8));
        assertEquals(2, BytesEncoding.BASE16.count("abcd".getBytes(StandardCharsets.US_ASCII), 0, 4));
        assertEquals(0, BytesEncoding.BASE16.count("", 0, 0));
    }
}
