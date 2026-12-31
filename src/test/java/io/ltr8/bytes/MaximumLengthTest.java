package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesFormat.WriteRefusal;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The texts and the octets at and past a maximum that the hub's {@code conformance/cases/README.md}, The options,
 * lists, and its {@code docs/adding-a-port.md} asks of each port's own tests, since no case of the suite holds 16 MiB:
 * in each encoding, through each read and each write, of a text, of octets, of a range and into an array, and the
 * check of a read and of a write. The value is octets each 0, and the text the one the format writes for it, made here
 * from the encoding's zero character and its padding. Each refusal is held to its constraint, its bound and its count,
 * through the library's exception and a caller's refusal. A refused read is judged from the text's length and its
 * last characters, and read once only to count it for the exception; a refused write is shown to have appended
 * nothing and written nothing into its array. The texts are of up to 268,435,458 characters, so these tests run on a
 * task of their own, {@code maximumLength}, with the heap they need.
 */
class MaximumLengthTest {

    private static final int DEFAULT = 16_777_216;
    private static final int MOST = 134_217_728;
    // A range is read of the text with these about it, which are none of any encoding.
    private static final String BEFORE = "xyz";
    private static final String AFTER = "$$$$";

    /** The text of {@code octets} octets of 0: the encoding's zero character for every bit, then {@code =} to a quantum. */
    private record Zeros(BytesEncoding encoding, int octets) {

        int data() {
            int bits = encoding == BytesEncoding.BASE16 ? 4 : encoding == BytesEncoding.BASE32 ? 5 : 6;
            return (int) Math.ceilDiv(octets * 8L, bits);
        }

        int length() {
            return Math.ceilDiv(data(), encoding.quantum) * encoding.quantum;
        }

        char at(int index) {
            return index < data() ? (encoding == BytesEncoding.BASE16 ? '0' : 'A') : '=';
        }

        /** The text, as ASCII octets, with {@code before} octets of {@link #BEFORE} ahead of it and {@link #AFTER} after. */
        byte[] ascii(int before) {
            byte[] text = new byte[before + length() + AFTER.length()];
            for (int i = 0; i < text.length; i++) {
                int at = i - before;
                text[i] = (byte) (at < 0 ? BEFORE.charAt(i % BEFORE.length())
                        : at < length() ? at(at) : AFTER.charAt(at - length()));
            }
            return text;
        }

        String string() {
            byte[] text = new byte[length()];
            Arrays.fill(text, 0, data(), (byte) at(0));
            Arrays.fill(text, data(), text.length, (byte) '=');
            return new String(text, StandardCharsets.ISO_8859_1);
        }

        /** Whether {@code text} from {@code at} is this text, character by character. */
        boolean in(CharSequence text, int at) {
            if (text.length() - at != length()) {
                return false;
            }
            for (int i = 0; i < length(); i++) {
                if (text.charAt(at + i) != at(i)) {
                    return false;
                }
            }
            return true;
        }

        boolean in(byte[] text, int at, int end) {
            if (end - at != length()) {
                return false;
            }
            for (int i = 0; i < length(); i++) {
                if (text[at + i] != at(i)) {
                    return false;
                }
            }
            return true;
        }
    }

    /** {@link Zeros}' text with {@link #BEFORE} ahead of it and {@link #AFTER} after, made as it is read and counted. */
    private static final class Ranged implements CharSequence {

        private final Zeros zeros;
        private long read;

        Ranged(Zeros zeros) {
            this.zeros = zeros;
        }

        @Override
        public int length() {
            return BEFORE.length() + zeros.length() + AFTER.length();
        }

        @Override
        public char charAt(int index) {
            read++;
            int at = index - BEFORE.length();
            return at < 0 ? BEFORE.charAt(index) : at < zeros.length() ? zeros.at(at) : AFTER.charAt(at - zeros.length());
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            throw new AssertionError("a text was copied to judge it");
        }
    }

    private static void zeros(int octets, byte[] read) {
        assertEquals(octets, read.length);
        assertTrue(allZero(read, 0, read.length));
    }

    private static boolean allZero(byte[] octets, int from, int to) {
        for (int i = from; i < to; i++) {
            if (octets[i] != 0) {
                return false;
            }
        }
        return true;
    }

    /** Every read and every write of {@code octets} octets of 0 by {@code format}, each answering them or their text. */
    private static void readAndWritten(BytesFormat format, int octets) {
        Zeros zeros = new Zeros(format.encoding(), octets);
        int length = zeros.length();
        {
            String text = zeros.string();
            zeros(octets, format.readBytes(text));
            zeros(octets, format.readValue(text, (o, from, to) -> Arrays.copyOfRange(o, from, to)));
            assertSame(text, format.readString(text));
            assertTrue(format.isValid(text));
            zeros(octets, format.tryReadBytes(text).orElseThrow());
            byte[] destination = new byte[octets + 1];
            Arrays.fill(destination, (byte) 1);
            assertEquals(octets + 1, format.read(destination, 1, text));
            assertTrue(allZero(destination, 1, octets + 1));
            assertTrue(format.isWritable(text));
            StringBuilder sink = new StringBuilder();
            format.write(sink, text);
            assertTrue(zeros.in(sink, 0), "the write of the text appends it as given");
        }
        {
            Ranged ranged = new Ranged(zeros);
            int from = BEFORE.length();
            zeros(octets, format.readBytes(ranged, from, from + length));
            assertTrue(format.isValid(ranged, from, from + length));
        }
        {
            byte[] ascii = zeros.ascii(BEFORE.length());
            int from = BEFORE.length();
            zeros(octets, format.readBytes(ascii, from, from + length));
            assertTrue(format.isValid(ascii, from, from + length));
            byte[] destination = new byte[octets];
            Arrays.fill(destination, (byte) 1);
            assertEquals(octets, format.read(destination, 0, ascii, from, from + length));
            assertTrue(allZero(destination, 0, octets));
        }
        {
            byte[] value = new byte[octets];
            assertTrue(format.isWritable(value));
            StringBuilder sink = new StringBuilder("x");
            format.write(sink, value);
            assertTrue(sink.charAt(0) == 'x' && zeros.in(sink, 1), "the text of the octets");
            sink = null;
            byte[] destination = new byte[length + 1];
            assertEquals(length + 1, format.write(destination, 1, value, 0, octets));
            assertTrue(zeros.in(destination, 1, length + 1), "the text of the octets, into an array");
        }
        {
            byte[] padded = new byte[octets + 4];
            Arrays.fill(padded, (byte) 0xFF);
            Arrays.fill(padded, 2, octets + 2, (byte) 0);
            assertTrue(format.isWritable(padded, 2, octets + 2));
            StringBuilder sink = new StringBuilder();
            format.write(sink, padded, 2, octets + 2);
            assertTrue(zeros.in(sink, 0), "the text of a range of octets");
        }
    }

    /** The constraint, the count and the bound of the refusal {@code call} throws. */
    private static List<Object> figures(Runnable call) {
        BytesConstraintException e = assertThrows(BytesConstraintException.class, call::run);
        return List.of(e.constraint(), e.count(), e.bound());
    }

    /** A caller's refusal, which answers the constraint, the count and the bound it is handed as {@link Handed}. */
    private static final class Handed extends RuntimeException implements ReadRefusal, WriteRefusal {

        final List<Object> figures;

        Handed() {
            this(List.of());
        }

        private Handed(List<Object> figures) {
            super(null, null, false, false);
            this.figures = figures;
        }

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                int index) {
            return new Handed(List.of(reason, index));
        }

        @Override
        public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint,
                long count, long bound) {
            return new Handed(List.of(constraint, count, bound));
        }

        @Override
        public RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason, int index) {
            return new Handed(List.of(reason, index));
        }

        @Override
        public RuntimeException length(BytesFormat format, Constraint constraint, long count, long bound) {
            return new Handed(List.of(constraint, count, bound));
        }
    }

    private static List<Object> handed(Runnable call) {
        return assertThrows(Handed.class, call::run).figures;
    }

    /** A destination with room for nothing written, filled so that a byte written into it is seen. */
    private static byte[] unwritten() {
        return unwritten(16);
    }

    /** A destination of {@code length} bytes, filled so that a byte written into it is seen. */
    private static byte[] unwritten(int length) {
        byte[] destination = new byte[length];
        Arrays.fill(destination, (byte) '#');
        return destination;
    }

    private static boolean untouched(byte[] destination) {
        for (byte b : destination) {
            if (b != '#') {
                return false;
            }
        }
        return true;
    }

    /**
     * Every read and every write of {@code octets} octets of 0 by the format of {@code encoding} and {@code options},
     * each refused for {@code constraint}
     * with {@code bound} as its bound and the octets as its count, through the library's exception and a caller's
     * refusal. A check reads no more of the text than its end, and a refusal thrown reads it once, to count it; a write
     * appends nothing, and writes nothing into an array that has no room, since the options are judged first.
     */
    private static void refused(BytesEncoding encoding, UnaryOperator<BytesFormat.Builder> options, int octets,
            Constraint constraint, long bound) {
        BytesFormat format = options.apply(BytesFormat.builder().encoding(encoding)).build();
        Handed handing = new Handed();
        BytesFormat caller = options.apply(BytesFormat.builder().encoding(encoding)).readRefusal(handing)
                .writeRefusal(handing).build();
        List<Object> expected = List.of(constraint, (long) octets, bound);
        Zeros zeros = new Zeros(format.encoding(), octets);
        int length = zeros.length();
        {
            String text = zeros.string();
            assertEquals(expected, figures(() -> format.readBytes(text)));
            assertEquals(expected, figures(() -> format.readString(text)));
            assertEquals(expected, handed(() -> caller.readBytes(text)));
            assertFalse(format.isValid(text));
            assertTrue(format.tryReadBytes(text).isEmpty());
            byte[] destination = unwritten();
            assertEquals(expected, figures(() -> format.read(destination, 0, text)));
            assertTrue(format.tryRead(destination, 0, text).isEmpty());
            assertTrue(untouched(destination));
            assertFalse(format.isWritable(text));
            StringBuilder sink = new StringBuilder("x");
            assertEquals(expected, figures(() -> format.write(sink, text)));
            assertEquals(expected, handed(() -> caller.write(sink, text)));
            assertEquals("x", sink.toString());
        }
        {
            Ranged ranged = new Ranged(zeros);
            int from = BEFORE.length();
            assertFalse(format.isValid(ranged, from, from + length));
            assertTrue(ranged.read <= 2 * 8, () -> ranged.read + " characters were read to judge the text");
            ranged.read = 0;
            assertEquals(expected, figures(() -> format.readBytes(ranged, from, from + length)));
            assertTrue(ranged.read <= length + 2 * 8, () -> ranged.read + " characters were read to count the text");
        }
        {
            byte[] ascii = zeros.ascii(BEFORE.length());
            int from = BEFORE.length();
            assertEquals(expected, figures(() -> format.readBytes(ascii, from, from + length)));
            assertEquals(expected, handed(() -> caller.readBytes(ascii, from, from + length)));
            assertFalse(format.isValid(ascii, from, from + length));
            byte[] destination = unwritten();
            assertEquals(expected, figures(() -> format.read(destination, 0, ascii, from, from + length)));
            assertTrue(untouched(destination));
        }
        {
            byte[] value = new byte[octets + 4];
            assertFalse(format.isWritable(value, 2, octets + 2));
            StringBuilder sink = new StringBuilder("x");
            assertEquals(expected, figures(() -> format.write(sink, value, 2, octets + 2)));
            assertEquals(expected, handed(() -> caller.write(sink, value, 2, octets + 2)));
            assertEquals("x", sink.toString(), "a refused write appends nothing");
            byte[] destination = unwritten();
            assertEquals(expected, figures(() -> format.write(destination, 0, value, 2, octets + 2)));
            assertEquals(expected, handed(() -> caller.write(destination, 0, value, 2, octets + 2)));
            assertTrue(untouched(destination), "a refused write writes nothing into its array");
            byte[] room = unwritten(length + 1);
            assertEquals(expected, figures(() -> format.write(room, 1, value, 2, octets + 2)));
            assertTrue(untouched(room), "a refused write writes nothing into an array with room for its text");
        }
        {
            byte[] value = new byte[octets];
            assertFalse(format.isWritable(value));
            StringBuilder sink = new StringBuilder("x");
            assertEquals(expected, figures(() -> format.write(sink, value)));
            assertEquals("x", sink.toString(), "a refused write appends nothing");
        }
    }

    /** With no option, 16,777,216 octets are read and written, and 16,777,217 refused for {@code MAX_LENGTH}. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void withNoOption16MebibytesAreReadAndWrittenAndOneOctetMoreIsRefused(BytesEncoding encoding) {
        readAndWritten(BytesFormat.builder().encoding(encoding).build(), DEFAULT);
        refused(encoding, builder -> builder, DEFAULT + 1, Constraint.MAX_LENGTH, DEFAULT);
    }

    /** With a {@code maxLength} of 128 MiB, that many octets are read and written, and one more refused. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void withAMaxLengthOf128MebibytesThatManyAreReadAndWrittenAndOneOctetMoreIsRefused(BytesEncoding encoding) {
        BytesFormat most = BytesFormat.builder().encoding(encoding).maxLength(MOST).build();
        assertEquals(MOST, most.maxLengthCeiling(), "the ceiling, whose refusal no option moves");
        readAndWritten(most, MOST);
        refused(encoding, builder -> builder.maxLength(MOST), MOST + 1, Constraint.MAX_LENGTH, most.maxLengthCeiling());
    }

    /**
     * With a {@code length} of 10 and no {@code maxLength}, 128 MiB of octets are refused for {@code LENGTH}, and one
     * more for {@code MAX_LENGTH} at 128 MiB, the maximum beside a length.
     */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void withALengthOf10TheMaximumIs128Mebibytes(BytesEncoding encoding) {
        refused(encoding, builder -> builder.length(10), MOST, Constraint.LENGTH, 10);
        refused(encoding, builder -> builder.length(10), MOST + 1, Constraint.MAX_LENGTH,
                BytesFormat.builder().encoding(encoding).length(10).build().maxLengthCeiling());
    }
}
