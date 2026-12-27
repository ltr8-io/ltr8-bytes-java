package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The bound on the number of octets, at its two sizes: 16 MiB, which every read has by default, and 128 MiB, the most an
 * option sets. The hub's suite holds no text of either size, so these tests make them.
 */
class LengthBoundTest {

    private static final int DEFAULT = 16_777_216;
    private static final int MOST = 134_217_728;

    /** The text of {@code octets} octets of 0, made as it is read, that counts the characters read of it. */
    private static final class Zeros implements CharSequence {

        private final char zero;
        private final int data;
        private final int length;
        private long read;

        Zeros(BytesEncoding encoding, int octets) {
            this.zero = encoding == BytesEncoding.BASE16 ? '0' : 'A';
            int bits = encoding == BytesEncoding.BASE16 ? 4 : encoding == BytesEncoding.BASE32 ? 5 : 6;
            this.data = (int) Math.ceilDiv(octets * 8L, bits);
            this.length = Math.ceilDiv(data, encoding.quantum) * encoding.quantum;
        }

        @Override
        public int length() {
            return length;
        }

        @Override
        public char charAt(int index) {
            read++;
            return index < data ? zero : '=';
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            throw new AssertionError("a text was copied to judge it");
        }

        byte[] octets() {
            byte[] octets = new byte[length];
            Arrays.fill(octets, (byte) zero);
            Arrays.fill(octets, data, length, (byte) '=');
            return octets;
        }
    }

    private static void refused(BytesFormat parser, CharSequence text, int count) {
        assertFalse(parser.isValid(text));
        assertTrue(parser.tryReadBytes(text).isEmpty());
        refused(count, assertThrows(BytesConstraintException.class, () -> parser.readBytes(text)));
        refused(count, assertThrows(BytesConstraintException.class,
                () -> parser.read(new byte[0], 0, text, 0, text.length())));
    }

    private static void refused(int count, BytesConstraintException refused) {
        assertEquals(Constraint.MAX_LENGTH, refused.constraint());
        assertEquals(count, refused.count());
    }

    /** A text of 16 MiB of octets is read by every plain read, and one octet more is refused by each. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aReadIsHeldTo16MebibytesByDefault(BytesEncoding encoding) {
        byte[] most = new Zeros(encoding, DEFAULT).octets();
        String text = new String(most, StandardCharsets.ISO_8859_1);
        byte[] zeros = new byte[DEFAULT];
        assertArrayEquals(zeros, Formats.of(encoding).readBytes(text));
        assertTrue(Formats.of(encoding).isValid(text));
        assertArrayEquals(zeros, Formats.of(encoding).tryReadBytes(text).orElseThrow());
        assertArrayEquals(zeros, Formats.of(encoding).readBytes(most, 0, most.length));
        assertTrue(Formats.of(encoding).isValid(most, 0, most.length));
        byte[] destination = new byte[DEFAULT];
        BytesFormat ending = Formats.of(encoding);
        assertEquals(DEFAULT, ending.read(destination, 0, text, 0, text.length()));
        assertEquals(DEFAULT, ending.read(destination, 0, most, 0, most.length));

        byte[] more = new Zeros(encoding, DEFAULT + 1).octets();
        String longer = new String(more, StandardCharsets.ISO_8859_1);
        refused(DEFAULT + 1, assertThrows(BytesConstraintException.class, () -> Formats.of(encoding).readBytes(longer)));
        assertFalse(Formats.of(encoding).isValid(longer));
        assertTrue(Formats.of(encoding).tryReadBytes(longer).isEmpty());
        refused(DEFAULT + 1, assertThrows(BytesConstraintException.class,
                () -> Formats.of(encoding).readBytes(more, 0, more.length)));
        assertFalse(Formats.of(encoding).isValid(more, 0, more.length));
        assertTrue(Formats.of(encoding).tryReadBytes(more, 0, more.length).isEmpty());
        refused(DEFAULT + 1, assertThrows(BytesConstraintException.class, () -> ending.read(destination, 0, longer, 0,
                longer.length())));
        refused(DEFAULT + 1, assertThrows(BytesConstraintException.class, () -> ending.read(destination, 0, more, 0,
                more.length)));
        refused(ConfigurableParserTest.readyMade(encoding), longer, DEFAULT + 1);
        // A range is held to its own text, however long the buffer is.
        assertTrue(Formats.of(encoding).isValid(longer, 0, 40));
    }

    /** A text of 128 MiB of octets is read where {@code maxLength} is that, and one octet more is refused. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aReadIsHeldTo128MebibytesAtMost(BytesEncoding encoding) {
        BytesFormat parser = Formats.builder(encoding).maxLength(MOST).build();
        Zeros most = new Zeros(encoding, MOST);
        assertTrue(parser.isValid(most));
        assertEquals(MOST, parser.readBytes(most).length);
        refused(parser, new Zeros(encoding, MOST + 1), MOST + 1);
        BytesFormat exact = Formats.builder(encoding).length(MOST).build();
        assertTrue(exact.isValid(most));
        assertFalse(exact.isValid(new Zeros(encoding, MOST + 1)));
        assertFalse(Formats.of(encoding).isValid(most));
    }

    /**
     * Under an exact length below 128 MiB, and no {@code maxLength}, the most is 128 MiB: a count of 128 MiB is refused
     * for {@code LENGTH}, and one octet more for {@code MAX_LENGTH} with 134,217,728, by a read and by a write of octets,
     * with and without a {@code minLength}. 1.0.0 refused both for {@code LENGTH}.
     */
    @Test
    void pastTheMostAnExactLengthIsRefusedForTheMost() {
        byte[] octets = new byte[MOST + 1];
        for (BytesFormat format : List.of(Formats.builder(BytesEncoding.BASE64).length(1000).build(),
                Formats.builder(BytesEncoding.BASE64).minLength(1).length(1000).build())) {
            List<Object> most = List.of(Constraint.LENGTH, (long) MOST, 1000L);
            List<Object> past = List.of(Constraint.MAX_LENGTH, MOST + 1L, (long) MOST);
            assertEquals(most, figures(() -> format.readBytes(new Zeros(BytesEncoding.BASE64, MOST))));
            assertEquals(past, figures(() -> format.readBytes(new Zeros(BytesEncoding.BASE64, MOST + 1))));
            assertEquals(most, figures(() -> format.write(new StringBuilder(), octets, 0, MOST)));
            assertEquals(past, figures(() -> format.write(new StringBuilder(), octets)));
            assertEquals(most, figures(() -> format.write(new byte[0], 0, octets, 1, MOST + 1)));
            assertEquals(past, figures(() -> format.write(new byte[0], 0, octets, 0, MOST + 1)));
        }
    }

    /** The constraint, the count and the bound of the refusal {@code call} throws. */
    private static List<Object> figures(Runnable call) {
        BytesConstraintException e = assertThrows(BytesConstraintException.class, call::run);
        return List.of(e.constraint(), e.count(), e.bound());
    }

    /** The bound is told from a text's length and its last characters, and a thrown refusal reads the text once. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aTextPastTheBoundIsNotReadToJudgeIt(BytesEncoding encoding) {
        Zeros text = new Zeros(encoding, DEFAULT + 1);
        BytesFormat parser = ConfigurableParserTest.readyMade(encoding);
        assertFalse(parser.isValid(text));
        assertTrue(parser.tryReadBytes(text).isEmpty());
        assertTrue(text.read <= 2 * 8, () -> text.read + " characters were read");
        text.read = 0;
        assertThrows(BytesConstraintException.class, () -> parser.readBytes(text));
        assertTrue(text.read <= text.length + 2 * 8, () -> text.read + " characters were read");
    }

    /**
     * A text refused for its form is read once, for its length in code points, and not again for the options where its
     * length in units settles them.
     */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aTextRefusedForItsFormIsNotReadForTheOptions(BytesEncoding encoding) {
        int length = 1 << 20;
        for (BytesFormat parser : List.of(Formats.builder(encoding).build(), Formats.builder(encoding).minLength(4).build(),
                Formats.builder(encoding).maxLength(length).build())) {
            Counted text = new Counted('$', length);
            assertThrows(BytesSyntaxException.class, () -> parser.readBytes(text));
            assertTrue(text.read <= length + 64, () -> text.read + " characters were read");
        }
    }

    /** The range of code points the length in units allows settles the option, so the count reported is the one read. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aTextAnOptionRefusesIsReadOnceForItsCount(BytesEncoding encoding) {
        int length = 1 << 20;
        Counted text = new Counted('\u00E9', length);
        assertEquals(Constraint.LENGTH, assertThrows(BytesConstraintException.class,
                () -> Formats.builder(encoding).length(4).build().readBytes(text)).constraint());
        assertTrue(text.read <= length + 2 * 8, () -> text.read + " characters were read");
    }

    /** {@code first}, then {@code length - 1} of {@code A}, a character of every encoding, each read counted. */
    private static final class Counted implements CharSequence {

        private final char first;
        private final int length;
        private long read;

        Counted(char first, int length) {
            this.first = first;
            this.length = length;
        }

        @Override
        public int length() {
            return length;
        }

        @Override
        public char charAt(int index) {
            read++;
            return index == 0 ? first : 'A';
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            throw new AssertionError("a text was copied to judge it");
        }
    }

    /** The one character, {@code length} times. */
    private record Same(char character, int length) implements CharSequence {

        @Override
        public char charAt(int index) {
            return character;
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            throw new AssertionError("a text was copied to judge it");
        }
    }

    /**
     * The bits of 400,000,000 characters pass an {@code int}, and so do those of 1,000,000,000 characters of three octets
     * of UTF-8, each counted one code point.
     */
    @Test
    void theNumberOfOctetsOfTheLongestTextsDoesNotOverflow() {
        refused(300_000_000, assertThrows(BytesConstraintException.class,
                () -> Formats.of(BytesEncoding.BASE64).readBytes(new Same('A', 400_000_000))));
        refused(750_000_000, assertThrows(BytesConstraintException.class,
                () -> Formats.of(BytesEncoding.BASE64).readBytes(new Same('\u4E2D', 1_000_000_000))));
    }

    /** A write is bounded as a read is, so that what a format writes it reads back: past the bound it appends nothing. */
    @Test
    void writingIsBoundedAsReadingIs() {
        byte[] octets = new byte[DEFAULT + 1];
        for (BytesEncoding encoding : BytesEncoding.values()) {
            StringBuilder sink = new StringBuilder("x");
            refused(DEFAULT + 1, assertThrows(BytesConstraintException.class,
                    () -> Formats.of(encoding).write(sink, octets)));
            assertEquals("x", sink.toString());
            assertEquals(encoding.textLength(octets.length), Formats.text(encoding, octets).length());
            assertEquals(encoding.textLength(DEFAULT), Formats.text(encoding, octets, 0, DEFAULT).length());
        }
    }

    /** The figures the README states are those the formats hold. */
    @Test
    void theReadmeStatesTheBounds() throws IOException {
        String readme = Files.readString(Path.of("README.md"));
        assertEquals(DEFAULT, Formats.of(BytesEncoding.BASE64).maxLength());
        assertEquals(MOST, Formats.builder(BytesEncoding.BASE64).length(1).build().maxLength());
        Formats.builder(BytesEncoding.BASE64).maxLength(MOST).build();
        assertThrows(IllegalArgumentException.class,
                () -> Formats.builder(BytesEncoding.BASE64).maxLength(MOST + 1).build());
        assertTrue(readme.contains("| `maxLength` | 16 MiB, 16,777,216 octets; 128 MiB, the most, where `length` is set "
                + "| 0 to 128 MiB, 134,217,728 | more octets |"));
        assertTrue(readme.contains(String.format(Locale.ROOT, "16 MiB of octets is %,d characters of base64 "
                + "and %,d of base16.", BytesEncoding.BASE64.textLength(DEFAULT),
                BytesEncoding.BASE16.textLength(DEFAULT))));
        assertTrue(readme.contains("BytesFormat.builder().maxLength(64 << 20).build()"));
    }
}
