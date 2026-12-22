package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Random;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A parser's value function and refusal, bound by its builder: what each is handed and when, whole and ranged, over
 * text and octets, into a new array and into the caller's; that their answer is the parse's; that {@code tryParse} and
 * {@code isValid} never call the refusal; that a short array is refused before anything is written, and that the room a
 * long one has about the octets is left as it was. That every verdict agrees with {@code parse} is
 * {@link InputAgreementTest}'s.
 */
class CallerFunctionsTest {

    private static final BytesParser<byte[]> FOUR = BytesEncoding.BASE16.parser().maxLength(4).build();

    /** A refusal a test asserts is never called. */
    private static <T> BytesRefusal<T> never() {
        return BytesRefusal.of((text, from, to, encoding, reason, index) -> {
            throw new AssertionError("the refusal was called for " + reason);
        }, (text, from, to, constraint, count, bound) -> {
            throw new AssertionError("the refusal was called for " + constraint);
        });
    }

    /** {@code of} answers each kind of refusal with its own function, the JDK decoder's with the syntax one. */
    @Test
    void ofRoutesEachKindToItsOwnFunction() {
        BytesRefusal<Integer> routed = BytesRefusal.of(
                (text, from, to, encoding, reason, index) -> -100 - reason.ordinal(),
                (text, from, to, constraint, count, bound) -> -200 - constraint.ordinal());
        BytesParser<Integer> four = Readings.reading(FOUR, Readings.END, routed);
        byte[] destination = new byte[8];
        assertEquals(-100 - Reason.CHARACTER.ordinal(), four.parse("zz", 0, 2, destination, 0));
        assertEquals(-100 - Reason.LENGTH.ordinal(), four.parse("abc", 0, 3, destination, 0));
        assertEquals(3, four.parse("ab", 0, 2, destination, 2));
        assertEquals(-200 - Constraint.MAX_LENGTH.ordinal(), four.parse("aabbccddee", 0, 10, destination, 0));
        assertEquals(-200 - Constraint.MAX_LENGTH.ordinal(), four.parse("aabbccddee"));
        String decoded = "A".repeat(40) + "A$AA";
        BytesParser<Integer> base64 = BytesEncoding.BASE64.parser().reading(Readings.END, routed).build();
        assertEquals(-100 - Reason.CHARACTER.ordinal(), base64.parse(decoded, 0, decoded.length(), new byte[33], 0));
        assertEquals(-100 - Reason.CHARACTER.ordinal(), base64.parse(decoded));
    }

    /** Every parser has a bound, and a refusal made by {@code of} answers a text past it as it says, never throwing. */
    @Test
    void aRefusalMadeByOfNeverThrowsForALongText() {
        BytesRefusal<Integer> never = BytesRefusal.of((text, from, to, encoding, reason, index) -> -1,
                (text, from, to, constraint, count, bound) -> -2);
        String past = "ab".repeat((16 << 20) + 1);
        byte[] octets = past.getBytes(StandardCharsets.US_ASCII);
        BytesParser<Integer> base16 = BytesEncoding.BASE16.parser().reading(Readings.END, never).build();
        assertEquals(-2, base16.parse(past, 0, past.length(), new byte[0], 0));
        assertEquals(-2, base16.parse(octets, 0, octets.length, new byte[0], 0));
        assertEquals(-2, base16.parse(past));
        assertEquals(-2, base16.parse(octets, 0, octets.length));
        assertEquals(-2, BytesEncoding.BASE64.parser().reading(Readings.END, never).build().parse(past));
    }

    /**
     * The JDK's refusal reaches the caller as the scanner's reason and index, by {@code syntax}, whatever the text is
     * held in; {@code decoder}, which every refusal has, is called by no read.
     */
    @Test
    void theDecodersRefusalIsTheScannersReasonAtItsIndex() {
        String text = "A".repeat(40) + "A$AA";
        byte[] octets = text.getBytes(StandardCharsets.US_ASCII);
        BytesParser<Integer> lambda = BytesEncoding.BASE64.parser().reading(Readings.END, BytesRefusal.of(
                (sequence, from, to, encoding, reason, index) -> reason == Reason.CHARACTER ? index : 0,
                (sequence, from, to, constraint, count, bound) -> {
                    throw new AssertionError(constraint);
                })).build();
        byte[] destination = new byte[33];
        assertEquals(41, lambda.parse(text, 0, text.length(), destination, 0));
        assertEquals(41, lambda.parse(text));
        assertEquals(41, lambda.parse(new StringBuilder(text)));
        BytesParser<Integer> cause = BytesEncoding.BASE64.parser().reading(Readings.END, new BytesRefusal<>() {
            @Override
            public Integer syntax(CharSequence sequence, int from, int to, BytesEncoding encoding, Reason reason,
                    int index) {
                return reason == Reason.CHARACTER ? -index : 0;
            }

            @Override
            public Integer decoder(CharSequence sequence, int from, int to, BytesEncoding encoding) {
                throw new AssertionError("decoder is called by no read");
            }

            @Override
            public Integer constraint(CharSequence sequence, int from, int to, Constraint constraint, int count,
                    long bound) {
                throw new AssertionError(constraint);
            }
        }).build();
        assertEquals(-41, cause.parse(text, 0, text.length(), destination, 0));
        String longer = "A".repeat(JdkBase64.SHORTEST_OCTETS) + "A$AA";
        byte[] longOctets = longer.getBytes(StandardCharsets.US_ASCII);
        assertEquals(-65, cause.parse(longOctets, 0, longOctets.length, new byte[99], 0));
        assertEquals(-65, cause.parse(longOctets, 0, longOctets.length));
        assertEquals(41, lambda.parse(octets, 0, octets.length, destination, 0),
                "octets this short are scanned, and refused for the character");
    }

    @Test
    void aRefusalsAnswerIsTheResultAndIsNotJudged() {
        BytesParser<Integer> answering = Readings.reading(FOUR, Readings.END, new BytesRefusal<>() {
            @Override
            public Integer syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason,
                    int index) {
                return 42;
            }

            @Override
            public Integer decoder(CharSequence text, int from, int to, BytesEncoding encoding) {
                return 44;
            }

            @Override
            public Integer constraint(CharSequence text, int from, int to, Constraint constraint, int count,
                    long bound) {
                return 43;
            }
        });
        assertEquals(42, answering.parse("zz", 0, 2, new byte[1], 0));
        assertEquals(43, answering.parse("aabbccddee", 0, 10, new byte[0], 0));
        assertEquals(42, answering.parse("zz".getBytes(StandardCharsets.US_ASCII), 0, 2, new byte[1], 0));
        assertEquals(42, answering.parse("zz"));
        assertEquals(43, answering.parse("aabbccddee"));
    }

    /** A constraint refusal is handed the count and the option, and nothing has been written for it. */
    @Test
    void aConstraintRefusalIsHandedTheCountAndTheBoundBeforeAnythingIsWritten() {
        byte[] destination = {9, 9, 9, 9};
        int[] handed = new int[3];
        BytesParser<Integer> parser = BytesEncoding.BASE64.parser().minLength(4).reading(Readings.END,
                BytesRefusal.of((text, from, to, encoding, reason, index) -> {
                    throw new AssertionError(reason);
                }, (text, from, to, constraint, count, bound) -> {
                    handed[0] = constraint.ordinal();
                    handed[1] = count;
                    handed[2] = (int) bound;
                    assertEquals("TWFu", text.subSequence(from, to).toString());
                    assertArrayEquals(new byte[] {9, 9, 9, 9}, destination);
                    return Readings.ending(BytesEncoding.BASE64).parse(text, from, to, destination, 0);
                })).build();
        assertEquals(3, parser.parse("<TWFu>", 1, 5, destination, 0));
        assertArrayEquals(new int[] {Constraint.MIN_LENGTH.ordinal(), 3, 4}, handed);
        assertArrayEquals(new byte[] {'M', 'a', 'n', 9}, destination, "the refusal accepted, reading them itself");
    }

    /** Over octets, a refusal is handed a view whose every character is the octet at the same index. */
    @Test
    void aRefusalOverOctetsIsHandedTheOctetsAsText() {
        byte[] text = "<TWé=>".getBytes(StandardCharsets.ISO_8859_1);
        StringBuilder handed = new StringBuilder();
        BytesParser<Integer> recording = BytesEncoding.BASE64.parser().reading(Readings.END, BytesRefusal.of(
                (sequence, from, to, encoding, reason, index) -> {
                    handed.append(sequence.length()).append(' ').append(sequence.subSequence(from, to)).append(' ')
                            .append(reason).append(' ').append(index).append(' ').append(sequence.charAt(index));
                    return -1;
                }, (sequence, from, to, constraint, count, bound) -> {
                    throw new AssertionError(constraint);
                })).build();
        assertEquals(-1, recording.parse(text, 1, 5, new byte[2], 0));
        assertEquals("6 TWé= CHARACTER 3 é", handed.toString());
        handed.setLength(0);
        assertEquals(-1, recording.parse(text, 1, 5));
        assertEquals("6 TWé= CHARACTER 3 é", handed.toString());
    }

    /** A value is made and refused through the octets and the text the parse is given, over each input and form. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void theBoundFunctionsReceiveWhatEachInputHandsThem(BytesEncoding encoding) {
        List<String> handed = new ArrayList<>();
        BytesParser<String> parser = encoding.parser().maxLength(64).reading((octets, from, to) -> {
            String made = octets.length + " " + from + " " + to + " " + HexFormat.of().formatHex(octets, from, to);
            handed.add(made);
            return made;
        }, BytesRefusal.of((text, from, to, refusing, reason, index) -> {
            String made = text.length() + " " + text.subSequence(from, to) + " " + refusing + " " + reason + " "
                    + index;
            handed.add(made);
            return made;
        }, (text, from, to, constraint, count, bound) -> {
            String made = text.length() + " " + text.subSequence(from, to) + " " + constraint + " " + count + " "
                    + bound;
            handed.add(made);
            return made;
        })).build();
        // Long enough that base64's is the JDK's to decode, as a String and as octets.
        byte[] octets = new byte[48];
        for (int i = 0; i < octets.length; i++) {
            octets[i] = (byte) (i * 7);
        }
        String text = encoding.text(octets);
        String hex = HexFormat.of().formatHex(octets);
        String buffer = "x=" + text + ";";
        byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
        byte[] asciiBuffer = buffer.getBytes(StandardCharsets.US_ASCII);
        int to = 2 + text.length();
        byte[] destination = new byte[octets.length + 5];

        String made = "48 0 48 " + hex;
        assertEquals(made, parser.parse(text));
        assertEquals(made, parser.parse(new StringBuilder(text)));
        assertEquals(made, parser.parse(CharBuffer.wrap(text)));
        assertEquals(made, parser.parse(buffer, 2, to));
        assertEquals(made, parser.parse(ascii, 0, ascii.length));
        assertEquals(made, parser.parse(asciiBuffer, 2, to));
        assertEquals(Optional.of(made), parser.tryParse(text));
        assertEquals(Optional.of(made), parser.tryParse(buffer, 2, to));
        assertEquals(Optional.of(made), parser.tryParse(asciiBuffer, 2, to));
        String written = "53 3 51 " + hex;
        assertEquals(written, parser.parse(text, 0, text.length(), destination, 3));
        assertEquals(written, parser.parse(buffer, 2, to, destination, 3));
        assertEquals(written, parser.parse(CharBuffer.wrap(buffer), 2, to, destination, 3));
        assertEquals(written, parser.parse(asciiBuffer, 2, to, destination, 3));
        assertEquals(written, parser.parse(ascii, 0, ascii.length, destination, 3));
        assertEquals(14, handed.size());

        handed.clear();
        String refused = "$" + text.substring(1);
        String refusedBuffer = "x=" + refused + ";";
        byte[] refusedAscii = refusedBuffer.getBytes(StandardCharsets.US_ASCII);
        // Base64's is the JDK's to refuse, as a String and as octets, and is scanned again for its reason and index.
        String scanned = refusedBuffer.length() + " " + refused + " " + encoding + " " + Reason.CHARACTER + " 2";
        assertEquals(scanned, parser.parse(refusedBuffer, 2, to));
        assertEquals(scanned, parser.parse(CharBuffer.wrap(refusedBuffer), 2, to));
        assertEquals(scanned, parser.parse(refusedAscii, 2, to));
        assertEquals(scanned, parser.parse(refusedBuffer, 2, to, destination, 0));
        assertEquals(scanned, parser.parse(refusedAscii, 2, to, destination, 0));
        String longer = encoding.text(new byte[65]);
        String constraint = (longer.length() + 2) + " " + longer + " " + Constraint.MAX_LENGTH + " 65 64";
        assertEquals(constraint, parser.parse("x=" + longer, 2, 2 + longer.length()));
        assertEquals(constraint, parser.parse(("x=" + longer).getBytes(StandardCharsets.US_ASCII), 2,
                2 + longer.length(), new byte[0], 0));
        assertEquals(7, handed.size());
    }

    /** With no {@code reading}, the value is the array the octets are in: a new one, or the caller's. */
    @Test
    void theDefaultValueIsTheArrayTheOctetsAreIn() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            BytesParser<byte[]> parser = ConfigurableParserTest.readyMade(encoding);
            for (int count : new int[] {0, 3, 32, 100}) {
                byte[] octets = new byte[count];
                Arrays.fill(octets, (byte) 0x41);
                String text = encoding.text(octets);
                byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
                String buffer = "x=" + text + ";";
                // The JDK decodes base64 and base64url of 24 characters or more in a String or a StringBuilder, and of
                // 64 or more as octets: the counts fall on both sides of each.
                List<Supplier<byte[]>> reads = List.of(() -> parser.parse(text),
                        () -> parser.parse(buffer, 2, 2 + text.length()),
                        () -> parser.parse(new StringBuilder(text)), () -> parser.parse(CharBuffer.wrap(text)),
                        () -> parser.parse(ascii, 0, ascii.length), () -> parser.tryParse(text).orElseThrow(),
                        () -> parser.tryParse(ascii, 0, ascii.length).orElseThrow());
                for (Supplier<byte[]> read : reads) {
                    byte[] first = read.get();
                    assertArrayEquals(octets, first);
                    assertNotSame(first, read.get());
                    if (count > 0) {
                        first[0] ^= 1;
                        assertArrayEquals(octets, read.get(), "a later read is not the array an earlier one returned");
                    }
                }
                byte[] destination = new byte[count + 4];
                assertSame(destination, parser.parse(text, 0, text.length(), destination, 2));
                assertSame(destination, parser.parse(ascii, 0, ascii.length, destination, 2));
                assertArrayEquals(octets, Arrays.copyOfRange(destination, 2, 2 + count));
            }
        }
        BytesValue<byte[]> value = BytesValue.octets();
        byte[] held = {1, 2, 3};
        assertSame(held, value.of(held, 1, 2));
    }

    /** The defaults hold no state, so that a parser with no {@code reading} is safe to share between threads. */
    @Test
    void theDefaultFunctionsHoldNoState() {
        for (Object function : List.of(BytesValue.octets(), BytesRefusal.throwing())) {
            for (Field field : function.getClass().getDeclaredFields()) {
                assertTrue(Modifier.isStatic(field.getModifiers()), field::toString);
            }
        }
    }

    /** {@code tryParse} makes its value with the bound function, and answers a refusal empty itself. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void tryParseMakesItsValueWithTheBoundFunctionAndNeverCallsTheBoundRefusal(BytesEncoding encoding) {
        BytesParser<Integer> parser = encoding.parser().maxLength(64).reading((octets, from, to) -> to - from,
                never()).build();
        byte[] octets = new byte[33];
        String text = encoding.text(octets);
        byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
        String buffer = "x=" + text + ";";
        assertEquals(Optional.of(33), parser.tryParse(text));
        assertEquals(Optional.of(33), parser.tryParse(buffer, 2, 2 + text.length()));
        assertEquals(Optional.of(33), parser.tryParse(ascii, 0, ascii.length));
        // Refused for a character, as base64 by the JDK as text and then as octets too, for the length and the count.
        for (String refused : List.of("$" + text.substring(1), "$" + encoding.text(new byte[48]).substring(1),
                text.substring(1), encoding.text(new byte[65]))) {
            byte[] refusedAscii = refused.getBytes(StandardCharsets.US_ASCII);
            assertEquals(Optional.empty(), parser.tryParse(refused), refused);
            assertEquals(Optional.empty(), parser.tryParse(new StringBuilder(refused), 0, refused.length()));
            assertEquals(Optional.empty(), parser.tryParse(CharBuffer.wrap(refused)), refused);
            assertEquals(Optional.empty(), parser.tryParse(refusedAscii, 0, refusedAscii.length), refused);
        }
    }

    /**
     * A value function's own {@code IllegalArgumentException} is the parse's, where {@link java.util.Base64}, whose
     * refusal is that exception's type, decoded the text: it is never taken for the decoder's refusal.
     */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void aValueFunctionsIllegalArgumentIsTheParsesOnTheJdksPath(BytesEncoding encoding) {
        IllegalArgumentException thrown = new IllegalArgumentException("the value function's");
        BytesParser<Object> parser = encoding.parser().reading((octets, from, to) -> {
            throw thrown;
        }, never()).build();
        String text = encoding.text(new byte[48]);
        byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
        String buffer = "x=" + text + ";";
        assertTrue(JdkBase64.decodes(encoding, text, 0, text.length(), false)
                && JdkBase64.decodes(encoding, ascii, 0, ascii.length, false));
        for (Executable parse : List.<Executable>of(
                () -> parser.parse(text),
                () -> parser.parse(buffer, 2, 2 + text.length()),
                () -> parser.parse(ascii, 0, ascii.length),
                () -> parser.tryParse(text),
                () -> parser.tryParse(buffer, 2, 2 + text.length()),
                () -> parser.tryParse(ascii, 0, ascii.length),
                () -> parser.parse(text, 0, text.length(), new byte[48], 0),
                () -> parser.parse(ascii, 0, ascii.length, new byte[48], 0))) {
            assertSame(thrown, assertThrows(IllegalArgumentException.class, parse));
        }
    }

    @Test
    void isValidCallsNeitherFunction() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            BytesParser<Object> parser = encoding.parser().maxLength(40).reading((octets, from, to) -> {
                throw new AssertionError("the value function was called");
            }, never()).build();
            String text = encoding.text(new byte[33]);
            byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
            assertTrue(parser.isValid(text));
            assertTrue(parser.isValid(ascii, 0, ascii.length));
            assertTrue(parser.isValid("x" + text, 1, 1 + text.length()));
            assertFalse(parser.isValid("$" + text.substring(1)));
            assertFalse(parser.isValid(encoding.text(new byte[41])));
            assertFalse(parser.isValid(ascii, 1, ascii.length));
        }
    }

    @Test
    void aValueOfNullIsNullToParseAndEmptyToTryParse() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            BytesParser<String> parser = encoding.parser().reading((octets, from, to) -> null,
                    BytesRefusal.<String>throwing()).build();
            String text = encoding.text(new byte[40]);
            byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
            assertNull(parser.parse(text));
            assertNull(parser.parse(ascii, 0, ascii.length));
            assertNull(parser.parse(text, 0, text.length(), new byte[40], 0));
            assertEquals(Optional.empty(), parser.tryParse(text));
            assertEquals(Optional.empty(), parser.tryParse(ascii, 0, ascii.length));
            assertThrows(BytesSyntaxException.class, () -> parser.parse("$" + text.substring(1)));
        }
    }

    /**
     * A parser that validates, written into the caller's array, answers a held {@code Boolean}, and its refusal keeps
     * why in a holder of the caller's, which {@code isValid} cannot say.
     */
    @Test
    void aBooleanParserValidatesAndItsRefusalKeepsTheReasonAndIndex() {
        final class Why {
            Enum<?> code;
            long at = -1;
        }
        Why why = new Why();
        BytesParser<Boolean> valid = BytesEncoding.BASE64.parser().maxLength(32).reading(
                (octets, from, to) -> Boolean.TRUE, BytesRefusal.of((text, from, to, encoding, reason, index) -> {
                    why.code = reason;
                    why.at = index;
                    return Boolean.FALSE;
                }, (text, from, to, constraint, count, bound) -> {
                    why.code = constraint;
                    why.at = bound;
                    return Boolean.FALSE;
                })).build();
        byte[] destination = new byte[32];
        String digest = "47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU=";
        assertSame(Boolean.TRUE, valid.parse(digest));
        assertSame(Boolean.TRUE, valid.parse(digest, 0, digest.length(), destination, 0));
        assertSame(Boolean.TRUE, valid.parse("<TWFu>", 1, 5));
        assertSame(Boolean.TRUE, valid.parse("TWFu".getBytes(StandardCharsets.US_ASCII), 0, 4, destination, 0));
        assertNull(why.code, "no refusal was called");

        assertSame(Boolean.FALSE, valid.parse("<TW$u>", 1, 5, destination, 0));
        assertEquals(Reason.CHARACTER + " 3", why.code + " " + why.at);
        assertSame(Boolean.FALSE, valid.parse("TWF"));
        assertEquals(Reason.LENGTH + " -1", why.code + " " + why.at);
        assertSame(Boolean.FALSE, valid.parse(BytesEncoding.BASE64.text(new byte[33])));
        assertEquals(Constraint.MAX_LENGTH + " 32", why.code + " " + why.at);
    }

    /** {@code reading} makes a new builder of the options so far: the one it is called on is left as it was. */
    @Test
    void readingLeavesTheBuilderItIsCalledOnAsItWas() {
        BytesParser.Builder<byte[]> options = BytesEncoding.BASE16.parser().maxLength(2);
        BytesParser<Integer> reading = options.reading(Readings.END, BytesRefusal.throwing()).build();
        options.maxLength(4);
        BytesParser<byte[]> octets = options.build();
        assertArrayEquals(new byte[] {1, 2, 3, 4}, octets.parse("01020304"));
        assertEquals(2, reading.parse("0102", 0, 4, new byte[2], 0));
        assertThrows(BytesConstraintException.class, () -> reading.parse("01020304"));
        assertEquals(OptionalLong.of(2), reading.maxLength());
        assertEquals(OptionalLong.of(4), octets.maxLength());
    }

    @Test
    void readingKeepsTheEncodingAndTheOptionsGivenBeforeIt() {
        BytesParser<String> parser = BytesEncoding.BASE32.parser().minLength(2).maxLength(4)
                .reading((octets, from, to) -> "", BytesRefusal.of(
                        (text, from, to, encoding, reason, index) -> encoding + " " + reason,
                        (text, from, to, constraint, count, bound) -> constraint + " " + bound))
                .length(3).build();
        assertEquals(BytesEncoding.BASE32, parser.encoding());
        assertEquals("", parser.parse("MFRGG==="));
        assertEquals("BASE32 CHARACTER", parser.parse("MFRGg==="));
        assertEquals("MIN_LENGTH 2", parser.parse("ME======"));
        assertEquals("MAX_LENGTH 4", parser.parse("MFRGGZDF"));
        assertEquals("LENGTH 3", parser.parse("MFRGGZA="));
        assertEquals("length 5 is above maxLength 4, so the parser would admit nothing", assertThrows(
                IllegalArgumentException.class, () -> BytesEncoding.BASE32.parser().maxLength(4)
                        .reading(Readings.END, BytesRefusal.throwing()).length(5).build()).getMessage());
    }

    @Test
    void readingTakesNoNullFunction() {
        assertEquals("value", assertThrows(NullPointerException.class,
                () -> BytesEncoding.BASE64.parser().reading(null, BytesRefusal.throwing())).getMessage());
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> BytesEncoding.BASE64.parser().reading(Readings.END, null)).getMessage());
        assertEquals("syntax", assertThrows(NullPointerException.class,
                () -> BytesRefusal.of(null, (text, from, to, constraint, count, bound) -> 0)).getMessage());
        assertEquals("constraint", assertThrows(NullPointerException.class,
                () -> BytesRefusal.of((text, from, to, encoding, reason, index) -> 0, null)).getMessage());
    }

    @Test
    void aParserIsImmutableByConstruction() {
        for (Field field : BytesParser.class.getDeclaredFields()) {
            assertTrue(Modifier.isFinal(field.getModifiers()), field::toString);
        }
    }

    /** The options, then the length, then the room in the array; nothing is written when the room is short. */
    @Test
    void aShortArrayIsRefusedBeforeAnythingIsWritten() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            BytesParser<byte[]> parser = ConfigurableParserTest.readyMade(encoding);
            byte[] octets = new byte[100];
            Arrays.fill(octets, (byte) 7);
            String text = encoding.text(octets);
            byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
            for (int[] room : new int[][] {{99, 0}, {100, 1}, {0, 0}, {100, -1}}) {
                byte[] destination = new byte[room[0]];
                assertThrows(IndexOutOfBoundsException.class, () -> parser.parse(text, 0, text.length(),
                        destination, room[1]), encoding::toString);
                assertThrows(IndexOutOfBoundsException.class, () -> parser.parse(ascii, 0, ascii.length,
                        destination, room[1]), encoding::toString);
                assertArrayEquals(new byte[room[0]], destination, encoding::toString);
            }
            byte[] none = new byte[0];
            assertEquals(Reason.LENGTH, assertThrows(BytesSyntaxException.class, () -> parser.parse(
                    text + "A", 0, text.length() + 1, none, 0)).reason());
            assertThrows(BytesConstraintException.class, () -> encoding.parser().maxLength(99).build().parse(text, 0,
                    text.length(), none, 0));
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
        BytesParser<Integer> parser = Readings.ending(ConfigurableParserTest.readyMade(encoding), -1);
        int count = encoding.count(text, 0, text.length());
        String buffer = "x=" + text + ";";
        for (int offset : new int[] {0, 3}) {
            for (CharSequence sequence : List.of(text, new StringBuilder(text), CharBuffer.wrap(text), buffer,
                    new StringBuilder(buffer), CharBuffer.wrap(buffer))) {
                int from = sequence.length() == text.length() ? 0 : 2;
                byte[] destination = filled(offset + count, filler);
                int end = parser.parse(sequence, from, from + text.length(), destination, offset);
                assertRoomLeft(text, octets, count, offset, end, destination, filler);
            }
            for (String held : List.of(text, buffer)) {
                int from = held.length() == text.length() ? 0 : 2;
                byte[] destination = filled(offset + count, filler);
                int end = parser.parse(held.getBytes(StandardCharsets.US_ASCII), from, from + text.length(),
                        destination, offset);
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
        byte[] destination = new byte[3];
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> BytesParser.BASE64.parse((CharSequence) null, 0, 0, destination, 0)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> BytesParser.BASE64.parse((byte[]) null, 0, 0, destination, 0)).getMessage());
        assertEquals("destination", assertThrows(NullPointerException.class,
                () -> BytesParser.BASE64.parse("TWFu", 0, 4, null, 0)).getMessage());
        assertEquals("destination", assertThrows(NullPointerException.class,
                () -> BytesParser.BASE16.parse("zz", 0, 2, null, 0)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> BytesEncoding.BASE16.count((byte[]) null, 0, 0)).getMessage());
        assertThrows(IndexOutOfBoundsException.class,
                () -> BytesParser.BASE64.parse("TWFu", 0, 5, destination, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> BytesEncoding.BASE64.count(new byte[4], 2, 1));
    }

    @Test
    void theThrowingRefusalIsOneInstance() {
        assertSame(BytesRefusal.throwing(), BytesRefusal.throwing());
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, () -> BytesRefusal.throwing()
                .syntax("<zz>", 1, 3, BytesEncoding.BASE16, Reason.CHARACTER, 1));
        assertEquals(Reason.DECODER, assertThrows(BytesSyntaxException.class, () -> BytesRefusal.throwing()
                .decoder("<zz>", 1, 3, BytesEncoding.BASE64)).reason());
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
