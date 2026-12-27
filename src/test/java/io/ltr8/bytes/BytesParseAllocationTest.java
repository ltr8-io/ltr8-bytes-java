package io.ltr8.bytes;

import static io.ltr8.bytes.AllocationProbe.sink;
import static io.ltr8.bytes.FormatParseAllocationTest.HELD;
import static io.ltr8.bytes.FormatParseAllocationTest.held;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * What a format's read and write allocate: on success, beyond the octets returned; on a refusal, by the throwing
 * form, by a refusal of the caller's that answers an exception it holds, and by the forms that do not throw. The README's
 * table states these figures, and this test and {@link FormatParseAllocationTest} hold each.
 *
 * <p>A base64 or base64url {@code String} or {@code StringBuilder} that {@link JdkBase64} decodes is copied for it, so
 * its {@code readBytes} and {@code tryReadBytes} cost that copy, in proportion to the text, and their refusals the JDK's
 * exception, which a {@code tryReadBytes} catches. Octets the JDK decodes are read in place, and into the caller's array
 * the JDK decodes a whole text only where the octets are all of that array, and otherwise into its own, copied across.
 * Every other read is in place, and costs the same for a {@code String}, another {@link CharSequence}, octets and a
 * range of a larger buffer. {@code isValid} always scans. Each is measured.
 */
class BytesParseAllocationTest {

    /** A SHA-256 digest's 32 octets. */
    private static final byte[] OCTETS = octets(32);

    /** Keeps an index a call returns, unboxed, so that a box is not counted as the call's. */
    private static volatile int isink;

    /** A value made of nothing it is handed, so that it allocates nothing. */
    private static final BytesValue<Boolean> TRUE = (octets, from, to) -> Boolean.TRUE;

    /** Why a validating format last refused, which its refusal keeps and nothing allocates. */
    private static final class Why {
        Enum<?> code;
        long at;
    }

    /**
     * {@code format}, validating: its refusal keeps why in {@code why} and answers {@link FormatParseAllocationTest#HELD},
     * an exception made once, so that it allocates nothing. A read of it is measured through
     * {@link FormatParseAllocationTest#held}, which catches that exception.
     */
    private static BytesFormat validating(BytesFormat format, Why why) {
        return Readings.refusing(format, new ReadRefusal() {
            @Override
            public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                    int index) {
                why.code = reason;
                why.at = index;
                return HELD;
            }

            @Override
            public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint,
                    long count, long bound) {
                why.code = constraint;
                why.at = bound;
                return HELD;
            }
        });
    }

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void eachEncoding(BytesEncoding encoding) {
        boolean copied = encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL;
        String text = Formats.text(encoding, OCTETS);
        String buffer = "x=" + text + ";";
        int from = 2;
        int to = from + text.length();
        StringBuilder builder = new StringBuilder(text);
        CharBuffer chars = CharBuffer.wrap(text);
        // The first character is outside every alphabet, so each refusal is found where the read begins.
        String refused = "$" + text.substring(1);
        String wrongLength = text.substring(1);
        BytesFormat readyMade = ConfigurableParserTest.readyMade(encoding);
        BytesFormat sixteen = Formats.builder(encoding).length(16).build();
        Why why = new Why();
        BytesFormat valid = validating(readyMade, why);
        BytesFormat validSixteen = validating(sixteen, why);
        byte[] ascii = text.getBytes(StandardCharsets.ISO_8859_1);

        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger(encoding + ", 32 octets, " + text.length()
                + " characters");
        Runnable octets = () -> sink = new byte[OCTETS.length];
        // A refusal's message names the encoding, and base64url's name is three characters longer than base64's.
        long named = encoding == BytesEncoding.BASE64URL ? 8 : 0;
        // A whole String is copied once, a range or a StringBuilder twice: to a String of the range, then its octets.
        beyond(ledger, copied, "readBytes", () -> sink = Formats.of(encoding).readBytes(text), octets, 64);
        beyond(ledger, copied, "readBytes ranged", () -> sink = Formats.of(encoding).readBytes(buffer, from, to), octets,
                152);
        beyond(ledger, copied, "readBytes StringBuilder", () -> sink = Formats.of(encoding).readBytes(builder), octets, 152);
        ledger.noneBeyond("readBytes CharBuffer", () -> sink = Formats.of(encoding).readBytes(chars), octets);
        ledger.beyondAtMost("tryReadBytes", () -> sink = Formats.of(encoding).tryReadBytes(text), octets, copied ? 80 : 16);
        ledger.beyondAtMost("tryReadBytes ranged", () -> sink = Formats.of(encoding).tryReadBytes(buffer, from, to), octets,
                copied ? 168 : 16);
        ledger.none("isValid", () -> sink = Formats.of(encoding).isValid(text));
        ledger.none("isValid ranged", () -> sink = Formats.of(encoding).isValid(buffer, from, to));
        ledger.throwsAtMost("readBytes refused, a character", BytesSyntaxException.class,
                () -> sink = Formats.of(encoding).readBytes(refused), (copied ? 10_200 : 4_992) + named);
        String refusedBuffer = "x=" + refused + ";";
        ledger.throwsAtMost("readBytes ranged refused, a character", BytesSyntaxException.class,
                () -> sink = Formats.of(encoding).readBytes(refusedBuffer, from, to), (copied ? 10_288 : 4_992) + named);
        StringBuilder refusedBuilder = new StringBuilder(refused);
        ledger.throwsAtMost("readBytes StringBuilder refused, a character", BytesSyntaxException.class,
                () -> sink = Formats.of(encoding).readBytes(refusedBuilder), (copied ? 10_288 : 4_992) + named);
        ledger.throwsAtMost("readBytes refused, the length", BytesSyntaxException.class,
                () -> sink = Formats.of(encoding).readBytes(wrongLength), 4_960 + named);
        ledger.atMost("tryReadBytes refused, a character", () -> sink = Formats.of(encoding).tryReadBytes(refused),
                copied ? 5_256 : 48);
        ledger.none("tryReadBytes refused, the length", () -> sink = Formats.of(encoding).tryReadBytes(wrongLength));
        ledger.none("isValid refused, a character", () -> sink = Formats.of(encoding).isValid(refused));
        ledger.none("isValid refused, the length", () -> sink = Formats.of(encoding).isValid(wrongLength));

        beyond(ledger, copied, "a format of no option, readBytes", () -> sink = readyMade.readBytes(text), octets, 64);
        beyond(ledger, copied, "a format of no option, readBytes ranged", () -> sink = readyMade.readBytes(buffer, from, to),
                octets, 152);
        ledger.beyondAtMost("a format of no option, tryReadBytes", () -> sink = readyMade.tryReadBytes(text), octets,
                copied ? 80 : 16);
        ledger.none("a format of no option, isValid", () -> sink = readyMade.isValid(text));
        ledger.throwsAtMost("a format of no option, readBytes refused", BytesSyntaxException.class,
                () -> sink = readyMade.readBytes(refused), (copied ? 10_200 : 4_992) + named);
        ledger.atMost("a format of no option, tryReadBytes refused", () -> sink = readyMade.tryReadBytes(refused),
                copied ? 5_256 : 48);
        ledger.none("a format of no option, isValid refused", () -> sink = readyMade.isValid(refused));

        ledger.throwsAtMost("length(16) format, readBytes refused, 32 octets", BytesConstraintException.class,
                () -> sink = sixteen.readBytes(text), 5_032);
        ledger.none("length(16) format, tryReadBytes refused", () -> sink = sixteen.tryReadBytes(text));
        ledger.none("length(16) format, isValid refused", () -> sink = sixteen.isValid(text));
        ledger.none("length(16) format, isWritable", () -> sink = sixteen.isWritable(OCTETS));

        // Into the caller's array: the text is counted, then read into it, by the parser with no reading, whose value
        // is that array, and by a validating parser, which answers a held Boolean and allocates nothing of its own.
        byte[] destination = new byte[OCTETS.length + 3];
        byte[] exact = new byte[OCTETS.length];
        byte[] asciiBuffer = buffer.getBytes(StandardCharsets.ISO_8859_1);
        byte[] asciiRefused = refused.getBytes(StandardCharsets.ISO_8859_1);
        byte[] asciiWrongLength = wrongLength.getBytes(StandardCharsets.ISO_8859_1);
        ledger.none("count", () -> sink = encoding.count(buffer, from, to));
        ledger.none("count, octets", () -> sink = encoding.count(asciiBuffer, from, to));
        intoArray(ledger, copied, "read into an array the octets fill", () -> isink = readyMade.read(exact, 0, text, 0,
                text.length()), 64);
        intoArray(ledger, copied, "read into an array with room after", () -> isink = readyMade.read(destination, 0, text,
                0, text.length()), 112);
        intoArray(ledger, copied, "read into an array, ranged, from offset 3", () -> isink = readyMade.read(destination, 3,
                buffer, from, to), 200);
        intoArray(ledger, copied, "read into an array the octets fill, a StringBuilder", () -> isink = readyMade.read(exact,
                0, 
                builder, 0, text.length()), 152);
        ledger.none("read into an array, a CharBuffer", () -> isink = readyMade.read(destination, 0, chars, 0,
                text.length()));
        intoArray(ledger, copied, "validating format, into an array the octets fill", held(() -> isink = valid.read(exact,
                0, text, 0, text.length())), 64);
        intoArray(ledger, copied, "validating format, into an array, ranged, from offset 3",
                held(() -> isink = valid.read(destination, 3, 
                buffer, from, to)), 200);
        ledger.none("validating format, into an array, a CharBuffer", held(() -> isink = valid.read(destination, 0, chars,
                0, text.length())));
        ledger.atMost("validating format, into an array refused, a character", held(() -> isink = valid.read(exact, 0,
                refused, 0, refused.length())), copied ? 5_208 : 0);
        ledger.atMost("validating format, into an array with room after refused, a character",
                held(() -> isink = valid.read(destination, 0, refused, 0, refused.length())), copied ? 5_256 : 0);
        ledger.none("validating format, into an array refused, the length", held(() -> isink = valid.read(destination, 0,
                wrongLength, 0, wrongLength.length())));
        ledger.none("length(16) validating format, into an array, refused",
                held(() -> isink = validSixteen.read(destination, 0, text, 0, text.length())));
        ledger.atMost("validating format, readValue", held(() -> sink = valid.readValue(text, TRUE)), copied ? 112 : 48);
        ledger.atMost("validating format, readValue ranged", held(() -> sink = valid.readValue(buffer, from, to, TRUE)),
                copied ? 200 : 48);
        ledger.atMost("validating format, readValue refused, a character", held(() -> sink = valid.readValue(refused, TRUE)),
                copied ? 5_256 : 48);
        ledger.none("validating format, readValue refused, the length", held(() -> sink = valid.readValue(wrongLength,
                TRUE)));
        ledger.atMost("validating format, tryReadValue", held(() -> sink = valid.tryReadValue(text, TRUE)),
                copied ? 128 : 64);
        ledger.atMost("validating format, tryReadValue refused, a character", held(() -> sink = valid.tryReadValue(refused,
                TRUE)),
                copied ? 5_256 : 48);
        ledger.none("validating format .isValid", held(() -> sink = valid.isValid(text)));
        ledger.throwsAtMost("read into an array refused, a character, throwing", BytesSyntaxException.class,
                () -> isink = readyMade.read(exact, 0, refused, 0, refused.length()),
                (copied ? 10_152 : 4_944) + named);

        if (copied) {
            missingPadding(ledger, encoding, text, octets);
        }

        // Octets, read in place: below the length the JDK decodes them from, which a SHA-256 digest is.
        ledger.noneBeyond("readBytes octets", () -> sink = Formats.of(encoding).readBytes(ascii, 0, ascii.length), octets);
        ledger.noneBeyond("readBytes octets, ranged", () -> sink = Formats.of(encoding).readBytes(asciiBuffer, from, to),
                octets);
        ledger.beyondAtMost("tryReadBytes octets, ranged", () -> sink = Formats.of(encoding).tryReadBytes(asciiBuffer, from,
                to), octets,
                16);
        ledger.none("isValid octets, ranged", () -> sink = Formats.of(encoding).isValid(asciiBuffer, from, to));
        ledger.none("readBytes octets into an array, ranged, from offset 3", () -> isink = readyMade.read(destination, 3,
                asciiBuffer, from, to));
        ledger.none("validating format, octets into an array, ranged, from offset 3",
                held(() -> isink = valid.read(destination, 3, 
                asciiBuffer, from, to)));
        ledger.atMost("validating format, octets into an array refused, a character",
                held(() -> isink = valid.read(destination, 0, asciiRefused, 0, asciiRefused.length)), 16);
        ledger.atMost("validating format, octets into an array refused, the length",
                held(() -> isink = valid.read(destination, 0, asciiWrongLength, 0, asciiWrongLength.length)), 16);
        ledger.none("tryReadBytes octets refused, the length",
                () -> sink = Formats.of(encoding).tryReadBytes(asciiWrongLength, 0,
                asciiWrongLength.length));
        ledger.atMost("tryReadBytes octets refused, a character",
                () -> sink = Formats.of(encoding).tryReadBytes(asciiRefused, 0,
                asciiRefused.length), 48);
        ledger.none("isValid octets refused, a character", () -> sink = Formats.of(encoding).isValid(asciiRefused, 0,
                asciiRefused.length));
        ledger.throwsAtMost("readBytes octets refused, a character", BytesSyntaxException.class,
                () -> sink = Formats.of(encoding).readBytes(asciiRefused, 0, asciiRefused.length), 5_008 + named);

        // The text written into the caller's array: base64's of 24 octets or more by the JDK's encoder, which
        // writes into the array only from its start and only all of an array of octets.
        byte[] textDestination = new byte[ascii.length + 3];
        ledger.none("write into an array, the whole array from 0", () -> isink = Formats.of(encoding).write(textDestination,
                0, OCTETS, 0, OCTETS.length));
        ledger.atMost("write into an array, 30 octets of the 32 from offset 3",
                () -> isink = Formats.of(encoding).write(textDestination, 3, OCTETS, 1, 31), copied ? 168 : 0);
    }

    /**
     * A parser that allows missing padding, of the digest's text with its {@code =} left off: the JDK decodes it as it
     * decodes the padded text. One {@code =} of two, which the JDK refuses, is scanned, here of 31 octets.
     */
    private static void missingPadding(AllocationProbe.Ledger ledger, BytesEncoding encoding, String text,
            Runnable octets) {
        BytesFormat lenient = Formats.builder(encoding).allowMissingPadding(true).build();
        String unpadded = text.substring(0, text.indexOf('='));
        String partly = Formats.text(encoding, Arrays.copyOf(OCTETS, 31));
        partly = partly.substring(0, partly.length() - 1);
        String scanned = partly;
        String refused = "$" + unpadded.substring(1);
        byte[] exact = new byte[OCTETS.length];
        ledger.beyondAtMost("allowing missing padding, readBytes unpadded", () -> sink = lenient.readBytes(unpadded),
                octets, 64);
        ledger.noneBeyond("allowing missing padding, readBytes one = of two, 31 octets",
                () -> sink = lenient.readBytes(scanned),
                () -> sink = new byte[31]);
        ledger.beyondAtMost("allowing missing padding, tryReadBytes unpadded", () -> sink = lenient.tryReadBytes(unpadded),
                octets, 80);
        ledger.none("allowing missing padding, isValid unpadded", () -> sink = lenient.isValid(unpadded));
        ledger.none("allowing missing padding, count unpadded", () -> isink = lenient.count(unpadded, 0,
                unpadded.length()));
        ledger.atMost("allowing missing padding, readBytes unpadded into an array the octets fill",
                () -> isink = lenient.read(exact, 0, unpadded, 0, unpadded.length()), 64);
        ledger.atMost("allowing missing padding, tryReadBytes unpadded refused, a character",
                () -> sink = lenient.tryReadBytes(refused), 5_256);
        ledger.none("allowing missing padding, isValid unpadded refused, a character",
                () -> sink = lenient.isValid(refused));
    }

    /** The copy {@link JdkBase64} takes grows with the text: a kibibyte's, and a refusal found at its end. */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void aKibibyteOfBase64(BytesEncoding encoding) {
        byte[] kibibyte = octets(1024);
        String text = Formats.text(encoding, kibibyte);
        String buffer = "x=" + text + ";";
        int from = 2;
        int to = from + text.length();
        StringBuilder builder = new StringBuilder(text);
        CharBuffer chars = CharBuffer.wrap(text);
        String refused = text.substring(0, text.length() - 5) + "$" + text.substring(text.length() - 4);

        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger(encoding + ", 1024 octets, " + text.length()
                + " characters");
        Runnable octets = () -> sink = new byte[kibibyte.length];
        ledger.beyondAtMost("readBytes", () -> sink = Formats.of(encoding).readBytes(text), octets, 1_384);
        ledger.beyondAtMost("readBytes ranged", () -> sink = Formats.of(encoding).readBytes(buffer, from, to), octets,
                2_792);
        ledger.beyondAtMost("readBytes StringBuilder", () -> sink = Formats.of(encoding).readBytes(builder), octets, 2_792);
        ledger.noneBeyond("readBytes CharBuffer", () -> sink = Formats.of(encoding).readBytes(chars), octets);
        ledger.beyondAtMost("tryReadBytes", () -> sink = Formats.of(encoding).tryReadBytes(text), octets, 1_400);
        ledger.throwsAtMost("readBytes refused, a character at the end", BytesSyntaxException.class,
                () -> sink = Formats.of(encoding).readBytes(refused),
                12_520);
        ledger.atMost("tryReadBytes refused, a character at the end",
                () -> sink = Formats.of(encoding).tryReadBytes(refused), 7_568);
        ledger.none("isValid refused, a character at the end", () -> sink = Formats.of(encoding).isValid(refused));

        // From the length the JDK decodes octets from: a whole array into an array its octets fill, and otherwise into
        // the JDK's own array, which a parse returns and a parse into the caller's array copies across.
        byte[] ascii = text.getBytes(StandardCharsets.ISO_8859_1);
        byte[] asciiBuffer = buffer.getBytes(StandardCharsets.ISO_8859_1);
        byte[] asciiRefused = refused.getBytes(StandardCharsets.ISO_8859_1);
        byte[] destination = new byte[kibibyte.length + 3];
        byte[] exact = new byte[kibibyte.length];
        BytesFormat readyMade = ConfigurableParserTest.readyMade(encoding);
        BytesFormat valid = validating(readyMade, new Why());
        ledger.noneBeyond("readBytes octets", () -> sink = Formats.of(encoding).readBytes(ascii, 0, ascii.length), octets);
        ledger.beyondAtMost("readBytes octets, ranged", () -> sink = Formats.of(encoding).readBytes(asciiBuffer, from, to),
                octets,
                112);
        ledger.none("readBytes octets into an array the octets fill", () -> isink = readyMade.read(exact, 0, ascii, 0,
                ascii.length));
        ledger.none("validating format, octets into an array the octets fill", held(() -> isink = valid.read(exact, 0,
                ascii, 0, ascii.length)));
        ledger.atMost("readBytes octets into an array with room after", () -> isink = readyMade.read(destination, 0, ascii,
                0, ascii.length), 1_040);
        ledger.atMost("readBytes octets into an array, ranged, from offset 3", () -> isink = readyMade.read(destination, 3,
                asciiBuffer, from, to), 1_152);
        ledger.atMost("validating format, octets into an array refused, a character at the end",
                held(() -> isink = valid.read(exact, 0, asciiRefused, 0, asciiRefused.length)), 5_160);
        // A refusal by the JDK of octets: a range is wrapped and decoded into an array of the JDK's before it throws.
        byte[] asciiRefusedBuffer = ("x=" + refused + ";").getBytes(StandardCharsets.ISO_8859_1);
        ledger.atMost("validating format, octets into an array refused, a character at the end, ranged",
                held(() -> isink = valid.read(exact, 0, asciiRefusedBuffer, from, to)), 6_256);
        ledger.atMost("validating format, readValue octets refused, a character at the end",
                held(() -> sink = valid.readValue(asciiRefused, 0, asciiRefused.length, TRUE)), 6_200);
        ledger.atMost("validating format, readValue octets refused, a character at the end, ranged",
                held(() -> sink = valid.readValue(asciiRefusedBuffer, from, to, TRUE)), 6_256);
        ledger.atMost("tryReadBytes octets refused, a character at the end", () -> sink = Formats.of(encoding).tryReadBytes(
                asciiRefused, 0, asciiRefused.length), 6_184);
        ledger.atMost("tryReadBytes octets refused, a character at the end, ranged",
                () -> sink = Formats.of(encoding).tryReadBytes(
                asciiRefusedBuffer, from, to), 6_240);
        ledger.throwsAtMost("readBytes octets refused, a character at the end", BytesSyntaxException.class,
                () -> sink = Formats.of(encoding).readBytes(asciiRefused, 0, asciiRefused.length),
                11_152);
        ledger.throwsAtMost("readBytes octets refused, a character at the end, ranged", BytesSyntaxException.class,
                () -> sink = Formats.of(encoding).readBytes(asciiRefusedBuffer, from, to),
                11_208);
        ledger.atMost("read into an array, from offset 3", () -> isink = readyMade.read(destination, 3, text, 0,
                text.length()), 2_424);
        byte[] textDestination = new byte[ascii.length + 3];
        ledger.none("write into an array, the whole array from 0", () -> isink = Formats.of(encoding).write(textDestination,
                0, kibibyte, 0, kibibyte.length));
        ledger.atMost("write into an array, the whole array from offset 3",
                () -> isink = Formats.of(encoding).write(textDestination, 3, kibibyte, 0, kibibyte.length), 1_496);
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
        String text = Formats.text(encoding, held);
        byte[] ascii = text.getBytes(StandardCharsets.ISO_8859_1);
        byte[] exact = new byte[held.length];
        byte[] longer = new byte[held.length + 1];
        BytesFormat parser = ConfigurableParserTest.readyMade(encoding);
        long filled = AllocationProbe.bytesPerCall(() -> isink = parser.read(exact, 0, text, 0, text.length()));
        long room = AllocationProbe.bytesPerCall(() -> isink = parser.read(longer, 0, text, 0, text.length()));
        assertTrue(room >= filled + held.length, room + " against " + filled);
        long octetsRoom = AllocationProbe.bytesPerCall(() -> isink = parser.read(longer, 0, ascii, 0, ascii.length));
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
