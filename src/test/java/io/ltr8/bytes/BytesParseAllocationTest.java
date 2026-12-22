package io.ltr8.bytes;

import static io.ltr8.bytes.AllocationProbe.sink;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * What a read and a write allocate: on success, beyond the octets or the text returned; on a refusal, by the throwing
 * form and by the forms that do not throw. The README's table states these figures, and this test holds each.
 *
 * <p>A base64 or base64url {@code String} or {@code StringBuilder} that {@link JdkBase64} decodes is copied for it, so
 * its {@code parse} and {@code tryParse} cost that copy, in proportion to the text, and their refusals the JDK's
 * exception, which a {@code tryParse} catches. Octets the JDK decodes are read in place, and into the caller's array
 * the JDK decodes a whole text only where the octets are all of that array, and otherwise into its own, copied across.
 * Every other read is in place, and costs the same for a {@code String}, another {@link CharSequence}, octets and a
 * range of a larger buffer. {@code isValid} always scans. Each is measured.
 */
class BytesParseAllocationTest {

    /** A SHA-256 digest's 32 octets. */
    private static final byte[] OCTETS = octets(32);

    /** Keeps an index a call returns, unboxed, so that a box is not counted as the call's. */
    private static volatile int isink;

    /** Why a validating parser last refused, which its refusal keeps and nothing allocates. */
    private static final class Why {
        Enum<?> code;
        long at;
    }

    /**
     * {@code parser}, validating: its value answers {@code TRUE}, and its refusal keeps why in {@code why} and answers
     * {@code FALSE}, so that neither allocates.
     */
    private static BytesParser<Boolean> validating(BytesParser<byte[]> parser, Why why) {
        return Readings.reading(parser, (octets, from, to) -> Boolean.TRUE, BytesRefusal.of(
                (text, from, to, encoding, reason, index) -> {
                    why.code = reason;
                    why.at = index;
                    return Boolean.FALSE;
                }, (text, from, to, constraint, count, bound) -> {
                    why.code = constraint;
                    why.at = bound;
                    return Boolean.FALSE;
                }));
    }

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void eachEncoding(BytesEncoding encoding) {
        boolean copied = encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL;
        String text = encoding.text(OCTETS);
        String buffer = "x=" + text + ";";
        int from = 2;
        int to = from + text.length();
        StringBuilder builder = new StringBuilder(text);
        CharBuffer chars = CharBuffer.wrap(text);
        // The first character is outside every alphabet, so each refusal is found where the read begins.
        String refused = "$" + text.substring(1);
        String wrongLength = text.substring(1);
        BytesParser<byte[]> readyMade = ConfigurableParserTest.readyMade(encoding);
        BytesParser<byte[]> sixteen = encoding.parser().length(16).build();
        Why why = new Why();
        BytesParser<Boolean> valid = validating(readyMade, why);
        BytesParser<Boolean> validSixteen = validating(sixteen, why);
        byte[] ascii = text.getBytes(StandardCharsets.ISO_8859_1);

        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger(encoding + ", 32 octets, " + text.length()
                + " characters");
        Runnable octets = () -> sink = new byte[OCTETS.length];
        // A refusal's message names the encoding, and base64url's name is three characters longer than base64's.
        long named = encoding == BytesEncoding.BASE64URL ? 8 : 0;
        // A whole String is copied once, a range or a StringBuilder twice: to a String of the range, then its octets.
        beyond(ledger, copied, "parse", () -> sink = encoding.parse(text), octets, 64);
        beyond(ledger, copied, "parse ranged", () -> sink = encoding.parse(buffer, from, to), octets, 152);
        beyond(ledger, copied, "parse StringBuilder", () -> sink = encoding.parse(builder), octets, 152);
        ledger.noneBeyond("parse CharBuffer", () -> sink = encoding.parse(chars), octets);
        ledger.beyondAtMost("tryParse", () -> sink = encoding.tryParse(text), octets, copied ? 80 : 16);
        ledger.beyondAtMost("tryParse ranged", () -> sink = encoding.tryParse(buffer, from, to), octets,
                copied ? 168 : 16);
        ledger.none("isValid", () -> sink = encoding.isValid(text));
        ledger.none("isValid ranged", () -> sink = encoding.isValid(buffer, from, to));
        ledger.throwsAtMost("parse refused, a character", BytesSyntaxException.class,
                () -> sink = encoding.parse(refused), (copied ? 10_200 : 4_992) + named);
        String refusedBuffer = "x=" + refused + ";";
        ledger.throwsAtMost("parse ranged refused, a character", BytesSyntaxException.class,
                () -> sink = encoding.parse(refusedBuffer, from, to), (copied ? 10_288 : 4_992) + named);
        StringBuilder refusedBuilder = new StringBuilder(refused);
        ledger.throwsAtMost("parse StringBuilder refused, a character", BytesSyntaxException.class,
                () -> sink = encoding.parse(refusedBuilder), (copied ? 10_288 : 4_992) + named);
        ledger.throwsAtMost("parse refused, the length", BytesSyntaxException.class,
                () -> sink = encoding.parse(wrongLength), 4_960 + named);
        ledger.atMost("tryParse refused, a character", () -> sink = encoding.tryParse(refused),
                copied ? 5_256 : 48);
        ledger.none("tryParse refused, the length", () -> sink = encoding.tryParse(wrongLength));
        ledger.none("isValid refused, a character", () -> sink = encoding.isValid(refused));
        ledger.none("isValid refused, the length", () -> sink = encoding.isValid(wrongLength));

        beyond(ledger, copied, "ready-made parser .parse", () -> sink = readyMade.parse(text), octets, 64);
        beyond(ledger, copied, "ready-made parser .parse ranged", () -> sink = readyMade.parse(buffer, from, to),
                octets, 152);
        ledger.beyondAtMost("ready-made parser .tryParse", () -> sink = readyMade.tryParse(text), octets,
                copied ? 80 : 16);
        ledger.none("ready-made parser .isValid", () -> sink = readyMade.isValid(text));
        ledger.throwsAtMost("ready-made parser .parse refused", BytesSyntaxException.class,
                () -> sink = readyMade.parse(refused), (copied ? 10_200 : 4_992) + named);
        ledger.atMost("ready-made parser .tryParse refused", () -> sink = readyMade.tryParse(refused),
                copied ? 5_256 : 48);
        ledger.none("ready-made parser .isValid refused", () -> sink = readyMade.isValid(refused));

        ledger.throwsAtMost("length(16) parser .parse refused, 32 octets", BytesConstraintException.class,
                () -> sink = sixteen.parse(text), 5_032);
        ledger.none("length(16) parser .tryParse refused", () -> sink = sixteen.tryParse(text));
        ledger.none("length(16) parser .isValid refused", () -> sink = sixteen.isValid(text));
        ledger.none("length(16) parser .violation", () -> sink = sixteen.violation(OCTETS));

        // Into the caller's array: the text is counted, then read into it, by the parser with no reading, whose value
        // is that array, and by a validating parser, which answers a held Boolean and allocates nothing of its own.
        byte[] destination = new byte[OCTETS.length + 3];
        byte[] exact = new byte[OCTETS.length];
        byte[] asciiBuffer = buffer.getBytes(StandardCharsets.ISO_8859_1);
        byte[] asciiRefused = refused.getBytes(StandardCharsets.ISO_8859_1);
        byte[] asciiWrongLength = wrongLength.getBytes(StandardCharsets.ISO_8859_1);
        ledger.none("count", () -> sink = encoding.count(buffer, from, to));
        ledger.none("count, octets", () -> sink = encoding.count(asciiBuffer, from, to));
        intoArray(ledger, copied, "parse into an array the octets fill", () -> sink = readyMade.parse(text, 0,
                text.length(), exact, 0), 64);
        intoArray(ledger, copied, "parse into an array with room after", () -> sink = readyMade.parse(text, 0,
                text.length(), destination, 0), 112);
        intoArray(ledger, copied, "parse into an array, ranged, from offset 3", () -> sink = readyMade.parse(buffer,
                from, to, destination, 3), 200);
        intoArray(ledger, copied, "parse into an array the octets fill, a StringBuilder", () -> sink = readyMade.parse(
                builder, 0, text.length(), exact, 0), 152);
        ledger.none("parse into an array, a CharBuffer", () -> sink = readyMade.parse(chars, 0, text.length(),
                destination, 0));
        intoArray(ledger, copied, "validating parser, into an array the octets fill", () -> sink = valid.parse(text, 0,
                text.length(), exact, 0), 64);
        intoArray(ledger, copied, "validating parser, into an array, ranged, from offset 3", () -> sink = valid.parse(
                buffer, from, to, destination, 3), 200);
        ledger.none("validating parser, into an array, a CharBuffer", () -> sink = valid.parse(chars, 0,
                text.length(), destination, 0));
        ledger.atMost("validating parser, into an array refused, a character", () -> sink = valid.parse(refused, 0,
                refused.length(), exact, 0), copied ? 5_208 : 0);
        ledger.atMost("validating parser, into an array with room after refused, a character",
                () -> sink = valid.parse(refused, 0, refused.length(), destination, 0), copied ? 5_256 : 0);
        ledger.none("validating parser, into an array refused, the length", () -> sink = valid.parse(wrongLength, 0,
                wrongLength.length(), destination, 0));
        ledger.none("length(16) validating parser, into an array, refused", () -> sink = validSixteen.parse(text, 0,
                text.length(), destination, 0));
        ledger.atMost("validating parser .parse", () -> sink = valid.parse(text), copied ? 112 : 48);
        ledger.atMost("validating parser .parse ranged", () -> sink = valid.parse(buffer, from, to),
                copied ? 200 : 48);
        ledger.atMost("validating parser .parse refused, a character", () -> sink = valid.parse(refused),
                copied ? 5_256 : 48);
        ledger.none("validating parser .parse refused, the length", () -> sink = valid.parse(wrongLength));
        ledger.atMost("validating parser .tryParse", () -> sink = valid.tryParse(text), copied ? 128 : 64);
        ledger.atMost("validating parser .tryParse refused, a character", () -> sink = valid.tryParse(refused),
                copied ? 5_256 : 48);
        ledger.none("validating parser .isValid", () -> sink = valid.isValid(text));
        ledger.throwsAtMost("parse into an array refused, a character, throwing", BytesSyntaxException.class,
                () -> sink = readyMade.parse(refused, 0, refused.length(), exact, 0),
                (copied ? 10_152 : 4_944) + named);

        if (copied) {
            missingPadding(ledger, encoding, text, octets);
        }

        // Octets, read in place: below the length the JDK decodes them from, which a SHA-256 digest is.
        ledger.noneBeyond("parse octets", () -> sink = encoding.parse(ascii, 0, ascii.length), octets);
        ledger.noneBeyond("parse octets, ranged", () -> sink = encoding.parse(asciiBuffer, from, to), octets);
        ledger.beyondAtMost("tryParse octets, ranged", () -> sink = encoding.tryParse(asciiBuffer, from, to), octets,
                16);
        ledger.none("isValid octets, ranged", () -> sink = encoding.isValid(asciiBuffer, from, to));
        ledger.none("parse octets into an array, ranged, from offset 3", () -> sink = readyMade.parse(asciiBuffer,
                from, to, destination, 3));
        ledger.none("validating parser, octets into an array, ranged, from offset 3", () -> sink = valid.parse(
                asciiBuffer, from, to, destination, 3));
        ledger.atMost("validating parser, octets into an array refused, a character",
                () -> sink = valid.parse(asciiRefused, 0, asciiRefused.length, destination, 0), 16);
        ledger.atMost("validating parser, octets into an array refused, the length",
                () -> sink = valid.parse(asciiWrongLength, 0, asciiWrongLength.length, destination, 0), 16);
        ledger.none("tryParse octets refused, the length", () -> sink = encoding.tryParse(asciiWrongLength, 0,
                asciiWrongLength.length));
        ledger.atMost("tryParse octets refused, a character", () -> sink = encoding.tryParse(asciiRefused, 0,
                asciiRefused.length), 48);
        ledger.none("isValid octets refused, a character", () -> sink = encoding.isValid(asciiRefused, 0,
                asciiRefused.length));
        ledger.throwsAtMost("parse octets refused, a character", BytesSyntaxException.class,
                () -> sink = encoding.parse(asciiRefused, 0, asciiRefused.length), 5_008 + named);

        // The text written into the caller's array: base64's of 24 octets or more by the JDK's encoder, which
        // writes into the array only from its start and only all of an array of octets.
        byte[] textDestination = new byte[ascii.length + 3];
        ledger.none("writeText, the whole array from 0", () -> isink = encoding.writeText(OCTETS, 0, OCTETS.length,
                textDestination, 0));
        ledger.atMost("writeText, 30 octets of the 32 from offset 3", () -> isink = encoding.writeText(OCTETS, 1, 31,
                textDestination, 3), copied ? 168 : 0);

        // The text is measured against the String its writer builds, over an array made beforehand: what the JDK
        // spends on building it cancels, and what is left is the library's. Base64's encoder is given a copy of a
        // part of the array, and base32's String copies the array it writes.
        Runnable written = written(encoding, OCTETS);
        ledger.beyondAtMost("text", () -> sink = encoding.text(OCTETS), written, TEXT_COPIED.get(encoding));
        ledger.beyondAtMost("text ranged, the whole array", () -> sink = encoding.text(OCTETS, 0, OCTETS.length), written,
                TEXT_COPIED.get(encoding));
        ledger.beyondAtMost("text ranged, 30 octets of the 32", () -> sink = encoding.text(OCTETS, 1, 31),
                written(encoding, Arrays.copyOfRange(OCTETS, 1, 31)), TEXT_RANGE_COPIED.get(encoding));
    }

    /**
     * A parser that allows missing padding, of the digest's text with its {@code =} left off: the JDK decodes it as it
     * decodes the padded text. One {@code =} of two, which the JDK refuses, is scanned, here of 31 octets.
     */
    private static void missingPadding(AllocationProbe.Ledger ledger, BytesEncoding encoding, String text,
            Runnable octets) {
        BytesParser<byte[]> lenient = encoding.parser().allowMissingPadding(true).build();
        String unpadded = text.substring(0, text.indexOf('='));
        String partly = encoding.text(Arrays.copyOf(OCTETS, 31));
        partly = partly.substring(0, partly.length() - 1);
        String scanned = partly;
        String refused = "$" + unpadded.substring(1);
        byte[] exact = new byte[OCTETS.length];
        ledger.beyondAtMost("allowing missing padding, parse unpadded", () -> sink = lenient.parse(unpadded),
                octets, 64);
        ledger.noneBeyond("allowing missing padding, parse one = of two, 31 octets", () -> sink = lenient.parse(scanned),
                () -> sink = new byte[31]);
        ledger.beyondAtMost("allowing missing padding, tryParse unpadded", () -> sink = lenient.tryParse(unpadded),
                octets, 80);
        ledger.none("allowing missing padding, isValid unpadded", () -> sink = lenient.isValid(unpadded));
        ledger.none("allowing missing padding, count unpadded", () -> isink = lenient.count(unpadded, 0,
                unpadded.length()));
        ledger.atMost("allowing missing padding, parse unpadded into an array the octets fill",
                () -> sink = lenient.parse(unpadded, 0, unpadded.length(), exact, 0), 64);
        ledger.atMost("allowing missing padding, tryParse unpadded refused, a character",
                () -> sink = lenient.tryParse(refused), 5_256);
        ledger.none("allowing missing padding, isValid unpadded refused, a character",
                () -> sink = lenient.isValid(refused));
    }

    private static final Map<BytesEncoding, Long> TEXT_COPIED = Map.of(BytesEncoding.BASE64, 0L,
            BytesEncoding.BASE64URL, 0L, BytesEncoding.BASE32, 72L, BytesEncoding.BASE16, 0L);

    private static final Map<BytesEncoding, Long> TEXT_RANGE_COPIED = Map.of(BytesEncoding.BASE64, 48L,
            BytesEncoding.BASE64URL, 48L, BytesEncoding.BASE32, 64L, BytesEncoding.BASE16, 0L);

    /** Builds the text of {@code octets} as {@code encoding}'s writer builds its {@code String}. */
    private static Runnable written(BytesEncoding encoding, byte[] octets) {
        return switch (encoding) {
            case BASE64 -> () -> sink = Base64.getEncoder().encodeToString(octets);
            case BASE64URL -> () -> sink = Base64.getUrlEncoder().encodeToString(octets);
            case BASE32 -> {
                byte[] ascii = encoding.text(octets).getBytes(StandardCharsets.ISO_8859_1);
                yield () -> sink = new String(ascii, StandardCharsets.ISO_8859_1);
            }
            case BASE16 -> () -> sink = HexFormat.of().formatHex(octets);
        };
    }

    /** The copy {@link JdkBase64} takes grows with the text: a kibibyte's, and a refusal found at its end. */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void aKibibyteOfBase64(BytesEncoding encoding) {
        byte[] kibibyte = octets(1024);
        String text = encoding.text(kibibyte);
        String buffer = "x=" + text + ";";
        int from = 2;
        int to = from + text.length();
        StringBuilder builder = new StringBuilder(text);
        CharBuffer chars = CharBuffer.wrap(text);
        String refused = text.substring(0, text.length() - 5) + "$" + text.substring(text.length() - 4);

        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger(encoding + ", 1024 octets, " + text.length()
                + " characters");
        Runnable octets = () -> sink = new byte[kibibyte.length];
        ledger.beyondAtMost("parse", () -> sink = encoding.parse(text), octets, 1_384);
        ledger.beyondAtMost("parse ranged", () -> sink = encoding.parse(buffer, from, to), octets, 2_792);
        ledger.beyondAtMost("parse StringBuilder", () -> sink = encoding.parse(builder), octets, 2_792);
        ledger.noneBeyond("parse CharBuffer", () -> sink = encoding.parse(chars), octets);
        ledger.beyondAtMost("tryParse", () -> sink = encoding.tryParse(text), octets, 1_400);
        ledger.throwsAtMost("parse refused, a character at the end", BytesSyntaxException.class,
                () -> sink = encoding.parse(refused),
                12_520);
        ledger.atMost("tryParse refused, a character at the end", () -> sink = encoding.tryParse(refused), 7_568);
        ledger.none("isValid refused, a character at the end", () -> sink = encoding.isValid(refused));

        // From the length the JDK decodes octets from: a whole array into an array its octets fill, and otherwise into
        // the JDK's own array, which a parse returns and a parse into the caller's array copies across.
        byte[] ascii = text.getBytes(StandardCharsets.ISO_8859_1);
        byte[] asciiBuffer = buffer.getBytes(StandardCharsets.ISO_8859_1);
        byte[] asciiRefused = refused.getBytes(StandardCharsets.ISO_8859_1);
        byte[] destination = new byte[kibibyte.length + 3];
        byte[] exact = new byte[kibibyte.length];
        BytesParser<byte[]> readyMade = ConfigurableParserTest.readyMade(encoding);
        BytesParser<Boolean> valid = validating(readyMade, new Why());
        ledger.noneBeyond("parse octets", () -> sink = encoding.parse(ascii, 0, ascii.length), octets);
        ledger.beyondAtMost("parse octets, ranged", () -> sink = encoding.parse(asciiBuffer, from, to), octets,
                112);
        ledger.none("parse octets into an array the octets fill", () -> sink = readyMade.parse(ascii, 0, ascii.length,
                exact, 0));
        ledger.none("validating parser, octets into an array the octets fill", () -> sink = valid.parse(ascii, 0,
                ascii.length, exact, 0));
        ledger.atMost("parse octets into an array with room after", () -> sink = readyMade.parse(ascii, 0,
                ascii.length, destination, 0), 1_040);
        ledger.atMost("parse octets into an array, ranged, from offset 3", () -> sink = readyMade.parse(asciiBuffer,
                from, to, destination, 3), 1_152);
        ledger.atMost("validating parser, octets into an array refused, a character at the end",
                () -> sink = valid.parse(asciiRefused, 0, asciiRefused.length, exact, 0), 5_160);
        // A refusal by the JDK of octets: a range is wrapped and decoded into an array of the JDK's before it throws.
        byte[] asciiRefusedBuffer = ("x=" + refused + ";").getBytes(StandardCharsets.ISO_8859_1);
        ledger.atMost("validating parser, octets into an array refused, a character at the end, ranged",
                () -> sink = valid.parse(asciiRefusedBuffer, from, to, exact, 0), 6_256);
        ledger.atMost("validating parser .parse octets refused, a character at the end",
                () -> sink = valid.parse(asciiRefused, 0, asciiRefused.length), 6_200);
        ledger.atMost("validating parser .parse octets refused, a character at the end, ranged",
                () -> sink = valid.parse(asciiRefusedBuffer, from, to), 6_256);
        ledger.atMost("tryParse octets refused, a character at the end", () -> sink = encoding.tryParse(
                asciiRefused, 0, asciiRefused.length), 6_184);
        ledger.atMost("tryParse octets refused, a character at the end, ranged", () -> sink = encoding.tryParse(
                asciiRefusedBuffer, from, to), 6_240);
        ledger.throwsAtMost("parse octets refused, a character at the end", BytesSyntaxException.class,
                () -> sink = encoding.parse(asciiRefused, 0, asciiRefused.length),
                11_152);
        ledger.throwsAtMost("parse octets refused, a character at the end, ranged", BytesSyntaxException.class,
                () -> sink = encoding.parse(asciiRefusedBuffer, from, to),
                11_208);
        ledger.atMost("parse into an array, from offset 3", () -> sink = readyMade.parse(text, 0, text.length(),
                destination, 3), 2_424);
        byte[] textDestination = new byte[ascii.length + 3];
        ledger.none("writeText, the whole array from 0", () -> isink = encoding.writeText(kibibyte, 0,
                kibibyte.length, textDestination, 0));
        ledger.atMost("writeText, the whole array from offset 3", () -> isink = encoding.writeText(kibibyte, 0,
                kibibyte.length, textDestination, 3), 1_496);
    }

    /**
     * The JDK decodes into the caller's array only where the octets fill it, and otherwise into an array of its own,
     * which is seen here as allocated. Its vector code may write over the room after the octets, and does on some
     * processors alone, so no test of that room holds it on the others.
     */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void anArrayWithRoomAfterTheOctetsIsNotTheJdksToDecodeInto(BytesEncoding encoding) {
        byte[] held = octets(1024);
        String text = encoding.text(held);
        byte[] ascii = text.getBytes(StandardCharsets.ISO_8859_1);
        byte[] exact = new byte[held.length];
        byte[] longer = new byte[held.length + 1];
        BytesParser<byte[]> parser = ConfigurableParserTest.readyMade(encoding);
        long filled = AllocationProbe.bytesPerCall(() -> sink = parser.parse(text, 0, text.length(), exact, 0));
        long room = AllocationProbe.bytesPerCall(() -> sink = parser.parse(text, 0, text.length(), longer, 0));
        assertTrue(room >= filled + held.length, room + " against " + filled);
        long octetsRoom = AllocationProbe.bytesPerCall(() -> sink = parser.parse(ascii, 0, ascii.length, longer, 0));
        assertTrue(octetsRoom >= held.length, octetsRoom + " bytes");
    }

    /** A read into the caller's array, which allocates nothing but the copy the JDK's decoder takes. */
    private static void intoArray(AllocationProbe.Ledger ledger, boolean copied, String entry, Runnable call,
            long ceiling) {
        if (copied) {
            ledger.atMost(entry, call, ceiling);
        } else {
            ledger.none(entry, call);
        }
    }

    private static void beyond(AllocationProbe.Ledger ledger, boolean copied, String entry, Runnable call,
            Runnable value, long ceiling) {
        if (copied) {
            ledger.beyondAtMost(entry, call, value, ceiling);
        } else {
            ledger.noneBeyond(entry, call, value);
        }
    }

    private static byte[] octets(int count) {
        byte[] octets = new byte[count];
        for (int i = 0; i < count; i++) {
            octets[i] = (byte) (i * 37 + 11);
        }
        return octets;
    }
}
