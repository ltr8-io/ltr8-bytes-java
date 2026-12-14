package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.io.ByteArrayOutputStream;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Every form agrees with {@link BytesParser#parse(CharSequence)} on every verdict, over a {@code String}, a
 * {@code StringBuilder}, a {@link CharBuffer} and the octets of the text's UTF-8 in a {@code byte[]}, whole and as a range
 * of a larger buffer, with no option set and with options: the octets, or the refusal's type, reason, index, constraint
 * and count, and its message where the text is the same held either way, as ASCII is. {@link Reason#DECODER} is given only
 * where {@link JdkBase64} decodes that kind of text ({@link ReasonTest} says exactly where), and a {@code CharBuffer},
 * which is always scanned, gives the reason and index of every other.
 */
class InputAgreementTest {

    private static final String POOL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/-_="
            + " \t\r\n.$\u0000\u007f\u0080éÿĀ中😀";

    /** A refusal of the caller's that records what it is handed and answers -1, as a caller reading no exception. */
    private static final class Recording implements BytesRefusal {

        String call;

        @Override
        public int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
            call = "syntax " + encoding + " " + reason + " " + index + " " + text.subSequence(from, to);
            return -1;
        }

        @Override
        public int constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit) {
            call = "constraint " + constraint + " " + count + " " + limit + " " + text.subSequence(from, to);
            return -1;
        }
    }

    private record Outcome(String octets, Class<?> type, Reason reason, int index, Constraint constraint, int count,
            String message) {

        Outcome shifted(int by) {
            return reason == null || index < 0 ? this : new Outcome(octets, type, reason, index + by, constraint,
                    count, message == null ? null : message.replace("index " + index, "index " + (index + by)));
        }

        /** The outcome with no message, for text whose octets quote it otherwise. */
        Outcome unworded() {
            return new Outcome(octets, type, reason, index, constraint, count, null);
        }
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void everyFormOverEveryKindOfInputAgrees(BytesEncoding encoding) {
        Random random = new Random(1306 + encoding.ordinal());
        List<BytesParser> parsers = List.of(ConfigurableParserTest.readyMade(encoding),
                encoding.parser().minLength(2).maxLength(40).build(), encoding.parser().length(16).build());
        for (String text : texts(encoding, random)) {
            for (BytesParser parser : parsers) {
                assertAgree(parser, text);
            }
        }
    }

    private static void assertAgree(BytesParser parser, String text) {
        BytesEncoding encoding = parser.encoding();
        Outcome scanned = outcome(() -> parser.parse(CharBuffer.wrap(text)));
        assertTrue(scanned.reason != Reason.DECODER, text);
        boolean base64 = encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL;
        boolean decodedAsText = base64 && text.length() >= JdkBase64.SHORTEST;
        Outcome asString = outcome(() -> parser.parse(text));
        assertEquals(expected(scanned, asString, decodedAsText), asString, text);
        boolean admitted = scanned.type == null;
        int count = encoding.count(text, 0, text.length());
        if (admitted) {
            assertEquals(scanned.octets.length() / 2, count, text);
        } else if ((scanned.reason == Reason.LENGTH || scanned.reason == Reason.PADDING
                && encoding == BytesEncoding.BASE32) && text.codePointCount(0, text.length()) == text.length()) {
            // The count sizes an array, so counts UTF-16 units; a text holding a surrogate pair is refused anyway.
            assertEquals(-1, count, text);
        }
        boolean ascii = text.chars().allMatch(c -> c < 0x80);
        byte[] octets = octets(text);
        if (ascii) {
            assertEquals(count, encoding.count(octets, 0, octets.length), text);
        }
        int octetCount = encoding.count(octets, 0, octets.length);
        int codePoints = text.codePointCount(0, text.length());
        // Octets count a length in characters as the text does, and differ in the units of an index and in how long a
        // text is before the JDK is given it, which it is by its units and refuses by its characters.
        boolean decodedAsOctets = base64 && octets.length >= JdkBase64.SHORTEST_OCTETS && octets.length % 4 == 0
                && codePoints >= JdkBase64.SHORTEST;
        Outcome ofOctets = scanned.type == BytesSyntaxException.class && scanned.reason != Reason.LENGTH && decodedAsOctets
                ? new Outcome(null, scanned.type, Reason.DECODER, -1, null, -1, null)
                : scanned.index < 0 ? scanned : new Outcome(null, scanned.type, scanned.reason,
                        octets(text.substring(0, scanned.index)).length, null, -1, scanned.message);

        for (int offset : new int[] {0, 3}) {
            String before = "x=".repeat(offset == 0 ? 0 : 1) + "é";
            String buffer = before + text + "==A";
            int from = before.length();
            int to = from + text.length();
            byte[] bufferOctets = octets(buffer);
            List<CharSequence> sequences = List.of(text, new StringBuilder(text), CharBuffer.wrap(text), buffer,
                    new StringBuilder(buffer), CharBuffer.wrap(buffer));
            for (CharSequence sequence : sequences) {
                int at = sequence.length() == text.length() ? 0 : from;
                int end = at + text.length();
                boolean decoded = decodedAsText && !(sequence instanceof CharBuffer);
                Outcome expected = expected(scanned, asString, decoded).shifted(at);
                assertEquals(expected, outcome(() -> parser.parse(sequence, at, end)), text);
                assertEquals(expected, into(ascii, offset, count,
                        destination -> parser.parse(sequence, at, end, destination, offset, BytesRefusal.throwing())),
                        text);
                assertEquals(admitted, parser.isValid(sequence, at, end), text);
                assertEquals(scanned.octets, parser.tryParse(sequence, at, end).map(HexFormat.of()::formatHex)
                        .orElse(null), text);
                assertRecorded(parser, expected, sequence, at, end, offset, count);
            }
            int octetsFrom = octets(before).length;
            for (byte[] array : List.of(octets, bufferOctets)) {
                int at = array == octets ? 0 : octetsFrom;
                int end = at + octets.length;
                boolean worded = ascii && ofOctets.reason != Reason.DECODER;
                Outcome expected = worded ? ofOctets.shifted(at) : ofOctets.unworded().shifted(at);
                Outcome parsed = outcome(() -> parser.parse(array, at, end));
                assertEquals(expected, worded ? parsed : parsed.unworded(), text);
                Outcome written = into(ascii, offset, octetCount,
                        destination -> parser.parse(array, at, end, destination, offset, BytesRefusal.throwing()));
                assertEquals(expected, worded ? written : written.unworded(), text);
                assertEquals(admitted, parser.isValid(array, at, end), text);
                assertEquals(scanned.octets, parser.tryParse(array, at, end).map(HexFormat.of()::formatHex)
                        .orElse(null), text);
                Recording recording = new Recording();
                byte[] destination = new byte[Math.max(octetCount, 0) + offset];
                int answered = parser.parse(array, at, end, destination, offset, recording);
                assertEquals(admitted ? offset + octetCount : -1, answered, text);
                if (!admitted) {
                    assertEquals(call(expected, array, at, end, parser), recording.call, text);
                }
            }
        }
        if (parser.length().isEmpty() && parser.minLength().isEmpty()) {
            BytesEncoding facade = parser.encoding();
            assertEquals(asString, outcome(() -> facade.parse(text)), text);
            assertEquals(admitted, facade.isValid(octets, 0, octets.length), text);
            assertEquals(asString, into(ascii, 0, count, destination -> facade.parse(text, 0, text.length(),
                    destination, 0, BytesRefusal.throwing())), text);
        }
    }

    /** A caller's refusal is handed what the exception carries, and its answer is the parse's. */
    private static void assertRecorded(BytesParser parser, Outcome expected, CharSequence sequence, int at, int end,
            int offset, int count) {
        Recording recording = new Recording();
        byte[] destination = new byte[Math.max(count, 0) + offset];
        int answered = parser.parse(sequence, at, end, destination, offset, recording);
        if (expected.type == null) {
            assertEquals(offset + count, answered);
            assertEquals(expected.octets, HexFormat.of().formatHex(destination, offset, destination.length));
            assertEquals(null, recording.call);
            return;
        }
        assertEquals(-1, answered);
        assertEquals(call(expected, sequence, at, end, parser), recording.call);
    }

    private static String call(Outcome expected, Object sequence, int at, int end, BytesParser parser) {
        String text = sequence instanceof byte[] array ? new String(array, at, end - at,
                StandardCharsets.ISO_8859_1) : ((CharSequence) sequence).subSequence(at, end)
                        .toString();
        if (expected.type == BytesConstraintException.class) {
            long limit = switch (expected.constraint) {
                case MIN_LENGTH -> parser.minLength().orElseThrow();
                case MAX_LENGTH -> parser.maxLength().orElseThrow();
                case LENGTH -> parser.length().orElseThrow();
            };
            return "constraint " + expected.constraint + " " + expected.count + " " + limit + " " + text;
        }
        return "syntax " + parser.encoding() + " " + expected.reason + " " + expected.index + " " + text;
    }

    /** The scanned outcome, or where the JDK decodes the text and refuses it, the decoder's. */
    private static Outcome expected(Outcome scanned, Outcome decodedString, boolean decoded) {
        if (decoded && scanned.type == BytesSyntaxException.class && decodedString.reason == Reason.DECODER) {
            return decodedString;
        }
        return scanned;
    }

    private interface Write {
        int into(byte[] destination);
    }

    /**
     * The parse into an array with room for the octets from {@code offset}, as the octets it wrote or its refusal. An
     * option refuses a text of ASCII before anything is written, and one beyond ASCII it may refuse after.
     */
    private static Outcome into(boolean ascii, int offset, int count, Write write) {
        byte[] destination = new byte[Math.max(count, 0) + offset];
        Arrays.fill(destination, (byte) 0x5A);
        Outcome outcome = outcome(() -> {
            int end = write.into(destination);
            assertEquals(destination.length, end);
            for (int i = 0; i < offset; i++) {
                assertEquals(0x5A, destination[i], "written before the offset");
            }
            return Arrays.copyOfRange(destination, offset, end);
        });
        if (outcome.type == BytesConstraintException.class && ascii) {
            byte[] untouched = new byte[destination.length];
            Arrays.fill(untouched, (byte) 0x5A);
            assertArrayEquals(untouched, destination, "written before a constraint refused the count");
        }
        return outcome;
    }

    private static Outcome outcome(Supplier<byte[]> parse) {
        try {
            return new Outcome(HexFormat.of().formatHex(parse.get()), null, null, -1, null, -1, null);
        } catch (BytesSyntaxException e) {
            return new Outcome(null, e.getClass(), e.reason(), e.index(), null, -1, e.getMessage());
        } catch (BytesConstraintException e) {
            return new Outcome(null, e.getClass(), null, -1, e.constraint(), e.count(), e.getMessage());
        }
    }

    /** The octets of {@code text}'s UTF-8, and of a lone surrogate, which has none, the three its form would have. */
    private static byte[] octets(String text) {
        ByteArrayOutputStream octets = new ByteArrayOutputStream();
        text.codePoints().forEach(c -> {
            if (Character.getType(c) == Character.SURROGATE) {
                octets.write(0xED);
                octets.write(c >> 6 & 0x3F | 0x80);
                octets.write(c & 0x3F | 0x80);
            } else {
                octets.writeBytes(Character.toString(c).getBytes(StandardCharsets.UTF_8));
            }
        });
        return octets.toByteArray();
    }

    /** Valid texts of every count to 200 octets, each changed at a place or two, and random texts. */
    private static List<String> texts(BytesEncoding encoding, Random random) {
        String alphabet = EquivalenceTest.alphabetOf(encoding);
        List<String> texts = new ArrayList<>();
        for (int n = 0; n < 600; n++) {
            byte[] octets = new byte[random.nextInt(4) == 0 ? random.nextInt(200) : random.nextInt(48)];
            random.nextBytes(octets);
            String valid = encoding.text(octets);
            texts.add(valid);
            StringBuilder changed = new StringBuilder(valid);
            for (int k = 1 + random.nextInt(2); k > 0 && !changed.isEmpty(); k--) {
                int at = random.nextInt(changed.length());
                String pool = random.nextBoolean() ? POOL : alphabet + "=";
                char c = pool.charAt(random.nextInt(pool.length()));
                switch (random.nextInt(3)) {
                    case 0 -> changed.setCharAt(at, c);
                    case 1 -> changed.insert(at, c);
                    default -> changed.deleteCharAt(at);
                }
            }
            texts.add(changed.toString());
        }
        for (int n = 0; n < 400; n++) {
            int length = encoding.quantum * random.nextInt(50);
            String text = EquivalenceTest.randomText(random, length, random.nextInt(3) == 0 ? POOL : alphabet + "=");
            texts.add(text);
        }
        return texts;
    }
}
