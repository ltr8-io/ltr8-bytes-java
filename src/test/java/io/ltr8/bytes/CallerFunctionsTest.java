package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesFormat.WriteRefusal;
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
 * A format's refusals, given to its builder, and the value function, given at the read: what each is handed and when,
 * whole and ranged, over text and octets, into a new array and into the caller's; that the exception a refusal answers
 * is the read's; that the quiet reads never call a refusal; that a short array is refused before anything is written,
 * and that the room a long one has about the octets is left as it was. That every verdict agrees with
 * {@code readBytes} is {@link InputAgreementTest}'s.
 */
class CallerFunctionsTest {

    private static final BytesFormat FOUR = Formats.builder(BytesEncoding.BASE16).maxLength(4).build();

    /** A refusal a test asserts is never called. */
    private static final ReadRefusal NEVER = new ReadRefusal() {
        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                int index) {
            throw new AssertionError("the refusal was called for " + reason);
        }

        @Override
        public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint,
                long count, long bound) {
            throw new AssertionError("the refusal was called for " + constraint);
        }
    };

    /** A refusal that records what it is handed, as each of its functions makes it, and answers the test's exception. */
    private static final class Told implements ReadRefusal {

        final List<String> handed = new ArrayList<>();
        private final Syntax syntax;
        private final Bound bound;

        Told(Syntax syntax, Bound bound) {
            this.syntax = syntax;
            this.bound = bound;
        }

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                int index) {
            handed.add(syntax.told(text, from, to, format.encoding(), reason, index));
            return Readings.ANSWERED;
        }

        @Override
        public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint,
                long count, long option) {
            handed.add(bound.told(text, from, to, constraint, count, option));
            return Readings.ANSWERED;
        }

        /** What {@code read} answers, or the last thing this refusal recorded where it refused. */
        String answer(Supplier<?> read) {
            try {
                return String.valueOf(read.get());
            } catch (RuntimeException e) {
                if (e != Readings.ANSWERED) {
                    throw e;
                }
                return handed.get(handed.size() - 1);
            }
        }
    }

    @FunctionalInterface
    private interface Syntax {
        String told(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index);
    }

    @FunctionalInterface
    private interface Bound {
        String told(CharSequence text, int from, int to, Constraint constraint, long count, long bound);
    }

    /** What a read into the caller's array answers, or -1 where it is refused. */
    private static int ended(java.util.function.IntSupplier read) {
        try {
            return read.getAsInt();
        } catch (BytesParserException e) {
            return -1;
        }
    }

    /** Each kind of refusal reaches its own function, the JDK decoder's as the syntax one. */
    @Test
    void eachKindOfRefusalReachesItsOwnFunction() {
        Told routed = new Told((text, from, to, encoding, reason, index) -> "syntax " + reason,
                (text, from, to, constraint, count, bound) -> "constraint " + constraint);
        BytesFormat four = Readings.refusing(FOUR, routed);
        byte[] destination = new byte[8];
        assertEquals("syntax CHARACTER", routed.answer(() -> four.read(destination, 0, "zz", 0, 2)));
        assertEquals("syntax LENGTH", routed.answer(() -> four.read(destination, 0, "abc", 0, 3)));
        assertEquals("3", routed.answer(() -> four.read(destination, 2, "ab", 0, 2)));
        assertEquals("constraint MAX_LENGTH", routed.answer(() -> four.read(destination, 0, "aabbccddee", 0, 10)));
        assertEquals("constraint MAX_LENGTH", routed.answer(() -> four.readBytes("aabbccddee")));
        String decoded = "A".repeat(40) + "A$AA";
        BytesFormat base64 = Formats.builder(BytesEncoding.BASE64).readRefusal(routed).build();
        assertEquals("syntax CHARACTER", routed.answer(() -> base64.read(new byte[33], 0, decoded, 0,
                decoded.length())));
        assertEquals("syntax CHARACTER", routed.answer(() -> base64.readBytes(decoded)));
        String past = "ab".repeat((16 << 20) + 1);
        byte[] octets = past.getBytes(StandardCharsets.US_ASCII);
        BytesFormat base16 = Formats.builder(BytesEncoding.BASE16).readRefusal(routed).build();
        assertEquals("constraint MAX_LENGTH", routed.answer(() -> base16.read(new byte[0], 0, past, 0, past.length())));
        assertEquals("constraint MAX_LENGTH", routed.answer(() -> base16.read(new byte[0], 0, octets, 0,
                octets.length)));
        assertEquals("constraint MAX_LENGTH", routed.answer(() -> base16.readBytes(past)));
        assertEquals("constraint MAX_LENGTH", routed.answer(() -> base16.readBytes(octets, 0, octets.length)));
    }

    /** The JDK's refusal reaches the caller as the scanner's reason and index, whatever the text is held in. */
    @Test
    void theDecodersRefusalIsTheScannersReasonAtItsIndex() {
        String text = "A".repeat(40) + "A$AA";
        byte[] octets = text.getBytes(StandardCharsets.US_ASCII);
        Told told = new Told((sequence, from, to, encoding, reason, index) -> reason + " " + index,
                (sequence, from, to, constraint, count, bound) -> {
                    throw new AssertionError(constraint);
                });
        BytesFormat format = Formats.builder(BytesEncoding.BASE64).readRefusal(told).build();
        byte[] destination = new byte[33];
        assertEquals("CHARACTER 41", told.answer(() -> format.read(destination, 0, text, 0, text.length())));
        assertEquals("CHARACTER 41", told.answer(() -> format.readBytes(text)));
        assertEquals("CHARACTER 41", told.answer(() -> format.readBytes(new StringBuilder(text))));
        String longer = "A".repeat(JdkBase64.SHORTEST_OCTETS) + "A$AA";
        byte[] longOctets = longer.getBytes(StandardCharsets.US_ASCII);
        assertEquals("CHARACTER 65", told.answer(() -> format.read(new byte[99], 0, longOctets, 0,
                longOctets.length)));
        assertEquals("CHARACTER 65", told.answer(() -> format.readBytes(longOctets, 0, longOctets.length)));
        assertEquals("CHARACTER 41", told.answer(() -> format.read(destination, 0, octets, 0, octets.length)),
                "octets this short are scanned, and refused for the character");
    }

    /** The exception a refusal answers is the one the read throws, as it is. */
    @Test
    void theExceptionARefusalAnswersIsTheReadsAsItIs() {
        IllegalStateException syntax = new IllegalStateException("syntax");
        IllegalStateException constraint = new IllegalStateException("constraint");
        BytesFormat answering = Readings.refusing(FOUR, new ReadRefusal() {
            @Override
            public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                    int index) {
                return syntax;
            }

            @Override
            public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint broken,
                    long count, long bound) {
                return constraint;
            }
        });
        assertSame(syntax, assertThrows(IllegalStateException.class, () -> answering.read(new byte[1], 0, "zz", 0,
                2)));
        assertSame(constraint, assertThrows(IllegalStateException.class, () -> answering.read(new byte[0], 0,
                "aabbccddee", 0, 10)));
        assertSame(syntax, assertThrows(IllegalStateException.class, () -> answering.read(new byte[1], 0,
                "zz".getBytes(StandardCharsets.US_ASCII), 0, 2)));
        assertSame(syntax, assertThrows(IllegalStateException.class, () -> answering.readBytes("zz")));
        assertSame(constraint, assertThrows(IllegalStateException.class, () -> answering.readBytes("aabbccddee")));
        assertSame(syntax, assertThrows(IllegalStateException.class, () -> answering.readString("zz")));
        assertSame(syntax, assertThrows(IllegalStateException.class, () -> answering.readValue("zz", 0, 2,
                (octets, from, to) -> "made")));
    }

    /** A constraint refusal is handed the count and the option, and nothing has been written for it. */
    @Test
    void aConstraintRefusalIsHandedTheCountAndTheBoundBeforeAnythingIsWritten() {
        byte[] destination = {9, 9, 9, 9};
        Told told = new Told((text, from, to, encoding, reason, index) -> {
            throw new AssertionError(reason);
        }, (text, from, to, constraint, count, bound) -> {
            assertEquals("TWFu", text.subSequence(from, to).toString());
            assertArrayEquals(new byte[] {9, 9, 9, 9}, destination);
            return constraint + " " + count + " " + bound;
        });
        BytesFormat format = Formats.builder(BytesEncoding.BASE64).minLength(4).readRefusal(told).build();
        assertEquals("MIN_LENGTH 3 4", told.answer(() -> format.read(destination, 0, "<TWFu>", 1, 5)));
        assertArrayEquals(new byte[] {9, 9, 9, 9}, destination);
    }

    /** Over octets, a refusal is handed a view whose every character is the octet at the same index. */
    @Test
    void aRefusalOverOctetsIsHandedTheOctetsAsText() {
        byte[] text = "<TWé=>".getBytes(StandardCharsets.ISO_8859_1);
        Told told = new Told((sequence, from, to, encoding, reason, index) -> sequence.length() + " "
                + sequence.subSequence(from, to) + " " + reason + " " + index + " " + sequence.charAt(index),
                (sequence, from, to, constraint, count, bound) -> {
                    throw new AssertionError(constraint);
                });
        BytesFormat recording = Formats.builder(BytesEncoding.BASE64).readRefusal(told).build();
        assertEquals("6 TWé= CHARACTER 3 é", told.answer(() -> recording.read(new byte[2], 0, text, 1, 5)));
        assertEquals("6 TWé= CHARACTER 3 é", told.answer(() -> recording.readBytes(text, 1, 5)));
        assertEquals("6 TWé= CHARACTER 3 é", told.answer(() -> recording.readString(text, 1, 5)));
    }

    /** A value is made through the octets the read is given, and refused through the text, over each input and form. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void theFunctionsReceiveWhatEachInputHandsThem(BytesEncoding encoding) {
        List<String> made = new ArrayList<>();
        BytesValue<String> value = (octets, from, to) -> {
            String answer = octets.length + " " + from + " " + to + " " + HexFormat.of().formatHex(octets, from, to);
            made.add(answer);
            return answer;
        };
        Told told = new Told((text, from, to, refusing, reason, index) -> text.length() + " "
                + text.subSequence(from, to) + " " + refusing + " " + reason + " " + index,
                (text, from, to, constraint, count, bound) -> text.length() + " " + text.subSequence(from, to) + " "
                        + constraint + " " + count + " " + bound);
        BytesFormat format = Formats.builder(encoding).maxLength(64).readRefusal(told).build();
        // Long enough that base64's is the JDK's to decode, as a String and as octets.
        byte[] octets = new byte[48];
        for (int i = 0; i < octets.length; i++) {
            octets[i] = (byte) (i * 7);
        }
        String text = Formats.text(encoding, octets);
        String hex = HexFormat.of().formatHex(octets);
        String buffer = "x=" + text + ";";
        byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
        byte[] asciiBuffer = buffer.getBytes(StandardCharsets.US_ASCII);
        int to = 2 + text.length();

        String whole = "48 0 48 " + hex;
        assertEquals(whole, format.readValue(text, value));
        assertEquals(whole, format.readValue(new StringBuilder(text), value));
        assertEquals(whole, format.readValue(CharBuffer.wrap(text), value));
        assertEquals(whole, format.readValue(buffer, 2, to, value));
        assertEquals(whole, format.readValue(ascii, 0, ascii.length, value));
        assertEquals(whole, format.readValue(asciiBuffer, 2, to, value));
        assertEquals(Optional.of(whole), format.tryReadValue(text, value));
        assertEquals(Optional.of(whole), format.tryReadValue(buffer, 2, to, value));
        assertEquals(Optional.of(whole), format.tryReadValue(asciiBuffer, 2, to, value));
        assertEquals(9, made.size());
        assertTrue(told.handed.isEmpty());

        made.clear();
        String refused = "$" + text.substring(1);
        String refusedBuffer = "x=" + refused + ";";
        byte[] refusedAscii = refusedBuffer.getBytes(StandardCharsets.US_ASCII);
        byte[] destination = new byte[octets.length + 5];
        // Base64's is the JDK's to refuse, as a String and as octets, and is scanned again for its reason and index.
        String scanned = refusedBuffer.length() + " " + refused + " " + encoding + " " + Reason.CHARACTER + " 2";
        assertEquals(scanned, told.answer(() -> format.readValue(refusedBuffer, 2, to, value)));
        assertEquals(scanned, told.answer(() -> format.readValue(CharBuffer.wrap(refusedBuffer), 2, to, value)));
        assertEquals(scanned, told.answer(() -> format.readValue(refusedAscii, 2, to, value)));
        assertEquals(scanned, told.answer(() -> format.read(destination, 0, refusedBuffer, 2, to)));
        assertEquals(scanned, told.answer(() -> format.read(destination, 0, refusedAscii, 2, to)));
        String longer = Formats.text(encoding, new byte[65]);
        String constraint = (longer.length() + 2) + " " + longer + " " + Constraint.MAX_LENGTH + " 65 64";
        assertEquals(constraint, told.answer(() -> format.readValue("x=" + longer, 2, 2 + longer.length(), value)));
        assertEquals(constraint, told.answer(() -> format.read(new byte[0], 0, ("x=" + longer).getBytes(
                StandardCharsets.US_ASCII), 2, 2 + longer.length())));
        assertEquals(7, told.handed.size());
        assertTrue(made.isEmpty());
    }

    /** {@code readBytes} answers a new array each time; the read into the caller's array answers where it ends. */
    @Test
    void readBytesAnswersANewArrayAndTheReadIntoTheCallersItsEnd() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            BytesFormat parser = ConfigurableParserTest.readyMade(encoding);
            for (int count : new int[] {0, 3, 32, 100}) {
                byte[] octets = new byte[count];
                Arrays.fill(octets, (byte) 0x41);
                String text = Formats.text(encoding, octets);
                byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
                String buffer = "x=" + text + ";";
                // The JDK decodes base64 and base64url of 24 characters or more in a String or a StringBuilder, and of
                // 64 or more as octets: the counts fall on both sides of each.
                List<Supplier<byte[]>> reads = List.of(() -> parser.readBytes(text),
                        () -> parser.readBytes(buffer, 2, 2 + text.length()),
                        () -> parser.readBytes(new StringBuilder(text)), () -> parser.readBytes(CharBuffer.wrap(text)),
                        () -> parser.readBytes(ascii, 0, ascii.length), () -> parser.tryReadBytes(text).orElseThrow(),
                        () -> parser.tryReadBytes(ascii, 0, ascii.length).orElseThrow(),
                        () -> parser.readValue(text, (held, from, to) -> Arrays.copyOfRange(held, from, to)));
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
                assertEquals(2 + count, parser.read(destination, 2, text, 0, text.length()));
                assertEquals(2 + count, parser.read(destination, 2, ascii, 0, ascii.length));
                assertArrayEquals(octets, Arrays.copyOfRange(destination, 2, 2 + count));
            }
        }
    }

    /** The defaults hold no state, so that a format with no refusal of the caller's is safe to share between threads. */
    @Test
    void theDefaultRefusalsHoldNoState() {
        for (Object function : List.of(ReadRefusal.throwing(), WriteRefusal.throwing())) {
            for (Field field : function.getClass().getDeclaredFields()) {
                assertTrue(Modifier.isStatic(field.getModifiers()), field::toString);
            }
        }
    }

    /** {@code tryReadValue} makes its value with the function it is given, and answers a refusal empty itself. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void tryReadValueMakesItsValueAndNeverCallsTheRefusal(BytesEncoding encoding) {
        BytesFormat parser = Formats.builder(encoding).maxLength(64).readRefusal(NEVER).build();
        BytesValue<Integer> value = (octets, from, to) -> to - from;
        byte[] octets = new byte[33];
        String text = Formats.text(encoding, octets);
        byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
        String buffer = "x=" + text + ";";
        assertEquals(Optional.of(33), parser.tryReadValue(text, value));
        assertEquals(Optional.of(33), parser.tryReadValue(buffer, 2, 2 + text.length(), value));
        assertEquals(Optional.of(33), parser.tryReadValue(ascii, 0, ascii.length, value));
        // Refused for a character, as base64 by the JDK as text and then as octets too, for the length and the count.
        for (String refused : List.of("$" + text.substring(1), "$" + Formats.text(encoding, new byte[48]).substring(1),
                text.substring(1), Formats.text(encoding, new byte[65]))) {
            byte[] refusedAscii = refused.getBytes(StandardCharsets.US_ASCII);
            assertEquals(Optional.empty(), parser.tryReadValue(refused, value), refused);
            assertEquals(Optional.empty(), parser.tryReadValue(new StringBuilder(refused), 0, refused.length(),
                    value));
            assertEquals(Optional.empty(), parser.tryReadValue(CharBuffer.wrap(refused), value), refused);
            assertEquals(Optional.empty(), parser.tryReadValue(refusedAscii, 0, refusedAscii.length, value), refused);
            assertEquals(Optional.empty(), parser.tryReadBytes(refused), refused);
            assertEquals(Optional.empty(), parser.tryReadString(refused), refused);
            assertTrue(parser.tryRead(new byte[99], 0, refused).isEmpty(), refused);
        }
    }

    /**
     * A value function's own {@code IllegalArgumentException} is the read's, where {@link java.util.Base64}, whose
     * refusal is that exception's type, decoded the text: it is never taken for the decoder's refusal.
     */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void aValueFunctionsIllegalArgumentIsTheReadsOnTheJdksPath(BytesEncoding encoding) {
        IllegalArgumentException thrown = new IllegalArgumentException("the value function's");
        BytesFormat parser = Formats.builder(encoding).readRefusal(NEVER).build();
        BytesValue<Object> value = (octets, from, to) -> {
            throw thrown;
        };
        String text = Formats.text(encoding, new byte[48]);
        byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
        String buffer = "x=" + text + ";";
        assertTrue(JdkBase64.decodes(encoding, text, 0, text.length(), false)
                && JdkBase64.decodes(encoding, ascii, 0, ascii.length, false));
        for (Executable parse : List.<Executable>of(
                () -> parser.readValue(text, value),
                () -> parser.readValue(buffer, 2, 2 + text.length(), value),
                () -> parser.readValue(ascii, 0, ascii.length, value),
                () -> parser.tryReadValue(text, value),
                () -> parser.tryReadValue(buffer, 2, 2 + text.length(), value),
                () -> parser.tryReadValue(ascii, 0, ascii.length, value))) {
            assertSame(thrown, assertThrows(IllegalArgumentException.class, parse));
        }
    }

    @Test
    void isValidCallsNoRefusal() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            BytesFormat parser = Formats.builder(encoding).maxLength(40).readRefusal(NEVER).build();
            String text = Formats.text(encoding, new byte[33]);
            byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
            assertTrue(parser.isValid(text));
            assertTrue(parser.isValid(ascii, 0, ascii.length));
            assertTrue(parser.isValid("x" + text, 1, 1 + text.length()));
            assertFalse(parser.isValid("$" + text.substring(1)));
            assertFalse(parser.isValid(Formats.text(encoding, new byte[41])));
            assertFalse(parser.isValid(ascii, 1, ascii.length));
        }
    }

    /**
     * A value function that answers null makes every read through it throw, whichever decoder read the text: a short
     * text and every base32 and base16 text are read by the scan, a long base64 text by the JDK's decoder, and a text
     * the JDK refused and the scan admits by the scan again. A refused text is still refused, and empty to a
     * {@code tryReadValue}, and the function is never called for it.
     */
    @Test
    void aValueFunctionThatAnswersNullMakesEveryReadThrow() {
        String message = "the value function answered null";
        for (BytesEncoding encoding : BytesEncoding.values()) {
            BytesFormat parser = Formats.of(encoding);
            int[] calls = {0};
            BytesValue<String> value = (octets, from, to) -> {
                calls[0]++;
                return null;
            };
            for (int size : new int[] {0, 3, 40}) {
                String text = Formats.text(encoding, new byte[size]);
                byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
                String ranged = "x" + text + "y";
                List<Executable> reads = List.of(() -> parser.readValue(text, value),
                        () -> parser.readValue(new StringBuilder(text), value),
                        () -> parser.readValue(CharBuffer.wrap(text), value),
                        () -> parser.readValue(ranged, 1, 1 + text.length(), value),
                        () -> parser.readValue(ascii, 0, ascii.length, value),
                        () -> parser.tryReadValue(text, value),
                        () -> parser.tryReadValue(new StringBuilder(text), value),
                        () -> parser.tryReadValue(ranged, 1, 1 + text.length(), value),
                        () -> parser.tryReadValue(ascii, 0, ascii.length, value),
                        () -> parser.hostRefused(text, 0, text.length(), null, 0, value),
                        () -> parser.hostRefused(ascii, 0, ascii.length, null, 0, value));
                for (Executable read : reads) {
                    int before = calls[0];
                    assertEquals(message, assertThrows(NullPointerException.class, read).getMessage(),
                            () -> encoding + " of " + size);
                    assertEquals(before + 1, calls[0], "the function is called once, and its null is not a refusal");
                }
                String refused = "$" + text;
                byte[] refusedAscii = refused.getBytes(StandardCharsets.US_ASCII);
                int before = calls[0];
                assertThrows(BytesSyntaxException.class, () -> parser.readValue(refused, value));
                assertEquals(Optional.empty(), parser.tryReadValue(refused, value));
                assertEquals(Optional.empty(), parser.tryReadValue(refusedAscii, 0, refusedAscii.length, value));
                assertEquals(before, calls[0], "no function is called for a text refused");
            }
        }
    }

    /** {@code build} makes a format of the options so far: the builder may be changed after, and the format is not. */
    @Test
    void aFormatIsNotChangedByItsBuilderAfterward() {
        BytesFormat.Builder options = Formats.builder(BytesEncoding.BASE16).maxLength(2);
        BytesFormat two = options.readRefusal(ReadRefusal.throwing()).build();
        options.maxLength(4);
        BytesFormat four = options.build();
        assertArrayEquals(new byte[] {1, 2, 3, 4}, four.readBytes("01020304"));
        assertEquals(2, two.read(new byte[2], 0, "0102", 0, 4));
        assertThrows(BytesConstraintException.class, () -> two.readBytes("01020304"));
        assertEquals(2, two.maxLength());
        assertEquals(4, four.maxLength());
    }

    @Test
    void aRefusalKeepsTheEncodingAndTheOptionsGivenAboutIt() {
        Told told = new Told((text, from, to, encoding, reason, index) -> encoding + " " + reason,
                (text, from, to, constraint, count, bound) -> constraint + " " + bound);
        BytesFormat parser = Formats.builder(BytesEncoding.BASE32).minLength(2).maxLength(4).readRefusal(told)
                .length(3).build();
        assertEquals(BytesEncoding.BASE32, parser.encoding());
        assertEquals(3, parser.readBytes("MFRGG===").length);
        assertEquals("BASE32 CHARACTER", told.answer(() -> parser.readBytes("MFRGg===")));
        assertEquals("MIN_LENGTH 2", told.answer(() -> parser.readBytes("ME======")));
        assertEquals("MAX_LENGTH 4", told.answer(() -> parser.readBytes("MFRGGZDF")));
        assertEquals("LENGTH 3", told.answer(() -> parser.readBytes("MFRGGZA=")));
        assertEquals("length 5 is above maxLength 4, so the format would admit nothing", assertThrows(
                IllegalArgumentException.class, () -> Formats.builder(BytesEncoding.BASE32).maxLength(4)
                        .readRefusal(ReadRefusal.throwing()).length(5).build()).getMessage());
    }

    @Test
    void noFunctionIsNull() {
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> Formats.builder(BytesEncoding.BASE64).readRefusal(null)).getMessage());
        assertEquals("refusal", assertThrows(NullPointerException.class,
                () -> Formats.builder(BytesEncoding.BASE64).writeRefusal(null)).getMessage());
        assertEquals("value", assertThrows(NullPointerException.class,
                () -> Formats.of(BytesEncoding.BASE64).readValue("TWFu", null)).getMessage());
        assertEquals("value", assertThrows(NullPointerException.class,
                () -> Formats.of(BytesEncoding.BASE64).tryReadValue("TWFu", null)).getMessage());
    }

    @Test
    void aFormatIsImmutableByConstruction() {
        for (Field field : BytesFormat.class.getDeclaredFields()) {
            assertTrue(Modifier.isFinal(field.getModifiers()), field::toString);
        }
    }

    /** The options, then the length, then the room in the array; nothing is written when the room is short. */
    @Test
    void aShortArrayIsRefusedBeforeAnythingIsWritten() {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            BytesFormat parser = ConfigurableParserTest.readyMade(encoding);
            byte[] octets = new byte[100];
            Arrays.fill(octets, (byte) 7);
            String text = Formats.text(encoding, octets);
            byte[] ascii = text.getBytes(StandardCharsets.US_ASCII);
            for (int[] room : new int[][] {{99, 0}, {100, 1}, {0, 0}, {100, -1}}) {
                byte[] destination = new byte[room[0]];
                assertThrows(IndexOutOfBoundsException.class, () -> parser.read(destination, room[1], text, 0,
                        text.length()), encoding::toString);
                assertThrows(IndexOutOfBoundsException.class, () -> parser.read(destination, room[1], ascii, 0,
                        ascii.length), encoding::toString);
                assertArrayEquals(new byte[room[0]], destination, encoding::toString);
            }
            byte[] none = new byte[0];
            assertEquals(Reason.LENGTH, assertThrows(BytesSyntaxException.class, () -> parser.read(none, 0,
                    text + "A", 0, text.length() + 1)).reason());
            assertThrows(BytesConstraintException.class, () -> Formats.builder(encoding).maxLength(99).build()
                    .read(none, 0, text, 0, text.length()));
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
                String text = Formats.text(encoding, octets);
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
        BytesFormat parser = ConfigurableParserTest.readyMade(encoding);
        int count = encoding.count(text, 0, text.length());
        String buffer = "x=" + text + ";";
        for (int offset : new int[] {0, 3}) {
            for (CharSequence sequence : List.of(text, new StringBuilder(text), CharBuffer.wrap(text), buffer,
                    new StringBuilder(buffer), CharBuffer.wrap(buffer))) {
                int from = sequence.length() == text.length() ? 0 : 2;
                byte[] destination = filled(offset + count, filler);
                int end = ended(() -> parser.read(destination, offset, sequence, from, from + text.length()));
                assertRoomLeft(text, octets, count, offset, end, destination, filler);
            }
            for (String held : List.of(text, buffer)) {
                int from = held.length() == text.length() ? 0 : 2;
                byte[] destination = filled(offset + count, filler);
                byte[] ascii = held.getBytes(StandardCharsets.US_ASCII);
                int end = ended(() -> parser.read(destination, offset, ascii, from, from + text.length()));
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
                () -> Formats.of(BytesEncoding.BASE64).read(destination, 0, (CharSequence) null, 0, 0)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> Formats.of(BytesEncoding.BASE64).read(destination, 0, (byte[]) null, 0, 0)).getMessage());
        assertEquals("destination", assertThrows(NullPointerException.class,
                () -> Formats.of(BytesEncoding.BASE64).read(null, 0, "TWFu", 0, 4)).getMessage());
        assertEquals("destination", assertThrows(NullPointerException.class,
                () -> Formats.of(BytesEncoding.BASE16).read(null, 0, "zz", 0, 2)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> BytesEncoding.BASE16.count((byte[]) null, 0, 0)).getMessage());
        assertThrows(IndexOutOfBoundsException.class,
                () -> Formats.of(BytesEncoding.BASE64).read(destination, 0, "TWFu", 0, 5));
        assertThrows(IndexOutOfBoundsException.class, () -> BytesEncoding.BASE64.count(new byte[4], 2, 1));
    }

    @Test
    void theThrowingRefusalIsOneInstance() {
        assertSame(ReadRefusal.throwing(), ReadRefusal.throwing());
        assertSame(WriteRefusal.throwing(), WriteRefusal.throwing());
        RuntimeException refused = ReadRefusal.throwing().syntax("<zz>", 1, 3, Formats.of(BytesEncoding.BASE16),
                Reason.CHARACTER, 1);
        assertEquals(assertThrows(BytesSyntaxException.class, () -> Formats.of(BytesEncoding.BASE16).readBytes("<zz>",
                1, 3)).getMessage(), refused.getMessage());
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
