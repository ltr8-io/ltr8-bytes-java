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
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The limit on the number of octets, at its two sizes: 16 MiB, which every read has by default, and 128 MiB, the most an
 * option sets. The hub's suite holds no text of either size, so these tests make them.
 */
class LengthLimitTest {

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

    private static void refused(BytesParser parser, CharSequence text, int count) {
        assertFalse(parser.isValid(text));
        assertTrue(parser.tryParse(text).isEmpty());
        refused(count, assertThrows(BytesConstraintException.class, () -> parser.parse(text)));
        refused(count, assertThrows(BytesConstraintException.class,
                () -> parser.parse(text, 0, text.length(), new byte[0], 0, BytesRefusal.throwing())));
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
        assertArrayEquals(zeros, encoding.parse(text));
        assertTrue(encoding.isValid(text));
        assertArrayEquals(zeros, encoding.tryParse(text).orElseThrow());
        assertArrayEquals(zeros, encoding.parse(most, 0, most.length));
        assertTrue(encoding.isValid(most, 0, most.length));
        byte[] destination = new byte[DEFAULT];
        assertEquals(DEFAULT, encoding.parse(text, 0, text.length(), destination, 0, BytesRefusal.throwing()));
        assertEquals(DEFAULT, encoding.parse(most, 0, most.length, destination, 0, BytesRefusal.throwing()));

        byte[] more = new Zeros(encoding, DEFAULT + 1).octets();
        String longer = new String(more, StandardCharsets.ISO_8859_1);
        refused(DEFAULT + 1, assertThrows(BytesConstraintException.class, () -> encoding.parse(longer)));
        assertFalse(encoding.isValid(longer));
        assertTrue(encoding.tryParse(longer).isEmpty());
        refused(DEFAULT + 1, assertThrows(BytesConstraintException.class,
                () -> encoding.parse(more, 0, more.length)));
        assertFalse(encoding.isValid(more, 0, more.length));
        assertTrue(encoding.tryParse(more, 0, more.length).isEmpty());
        refused(DEFAULT + 1, assertThrows(BytesConstraintException.class, () -> encoding.parse(longer, 0,
                longer.length(), destination, 0, BytesRefusal.throwing())));
        refused(DEFAULT + 1, assertThrows(BytesConstraintException.class, () -> encoding.parse(more, 0,
                more.length, destination, 0, BytesRefusal.throwing())));
        refused(ConfigurableParserTest.readyMade(encoding), longer, DEFAULT + 1);
        // A range is held to its own text, however long the buffer is.
        assertTrue(encoding.isValid(longer, 0, 40));
    }

    /** A text of 128 MiB of octets is read where {@code maxLength} is that, and one octet more is refused. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aReadIsHeldTo128MebibytesAtMost(BytesEncoding encoding) {
        BytesParser parser = encoding.parser().maxLength(MOST).build();
        Zeros most = new Zeros(encoding, MOST);
        assertTrue(parser.isValid(most));
        assertEquals(MOST, parser.parse(most).length);
        refused(parser, new Zeros(encoding, MOST + 1), MOST + 1);
        BytesParser exact = encoding.parser().length(MOST).build();
        assertTrue(exact.isValid(most));
        assertFalse(exact.isValid(new Zeros(encoding, MOST + 1)));
        assertFalse(encoding.isValid(most));
    }

    /** The limit is told from a text's length and its last characters, and a thrown refusal reads the text once. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aTextPastTheLimitIsNotReadToJudgeIt(BytesEncoding encoding) {
        Zeros text = new Zeros(encoding, DEFAULT + 1);
        BytesParser parser = ConfigurableParserTest.readyMade(encoding);
        assertFalse(parser.isValid(text));
        assertTrue(parser.tryParse(text).isEmpty());
        assertTrue(text.read <= 2 * 8, () -> text.read + " characters were read");
        text.read = 0;
        assertThrows(BytesConstraintException.class, () -> parser.parse(text));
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
        for (BytesParser parser : new BytesParser[] {encoding.parser().build(), encoding.parser().minLength(4).build(),
                encoding.parser().maxLength(length).build()}) {
            Counted text = new Counted('$', length);
            assertThrows(BytesSyntaxException.class, () -> parser.parse(text));
            assertTrue(text.read <= length + 64, () -> text.read + " characters were read");
        }
    }

    /** The bounds settle the option from the length in units, so the count the refusal reports is the one read. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aTextAnOptionRefusesIsReadOnceForItsCount(BytesEncoding encoding) {
        int length = 1 << 20;
        Counted text = new Counted('\u00E9', length);
        assertEquals(Constraint.LENGTH, assertThrows(BytesConstraintException.class,
                () -> encoding.parser().length(4).build().parse(text)).constraint());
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
                () -> BytesParser.BASE64.parse(new Same('A', 400_000_000))));
        refused(750_000_000, assertThrows(BytesConstraintException.class,
                () -> BytesParser.BASE64.parse(new Same('\u4E2D', 1_000_000_000))));
    }

    @Test
    void writingIsNotLimited() {
        byte[] octets = new byte[DEFAULT + 1];
        for (BytesEncoding encoding : BytesEncoding.values()) {
            assertEquals(encoding.textLength(octets.length), encoding.text(octets).length());
        }
    }

    /** The figures the README states are those the parsers hold. */
    @Test
    void theReadmeStatesTheLimits() throws IOException {
        String readme = Files.readString(Path.of("README.md"));
        assertEquals(DEFAULT, BytesParser.BASE64.maxLength().orElseThrow());
        BytesEncoding.BASE64.parser().maxLength(MOST).build();
        assertThrows(IllegalArgumentException.class, () -> BytesEncoding.BASE64.parser().maxLength(MOST + 1).build());
        assertTrue(readme.contains("| `maxLength` | 16 MiB, 16,777,216 octets; none where `length` is set "
                + "| 0 to 128 MiB, 134,217,728 | more octets |"));
        assertTrue(readme.contains(String.format(Locale.ROOT, "16 MiB of octets is %,d characters of base64 "
                + "and %,d of base16.", BytesEncoding.BASE64.textLength(DEFAULT),
                BytesEncoding.BASE16.textLength(DEFAULT))));
        assertTrue(readme.contains("BytesEncoding.BASE64.parser().maxLength(64 << 20).build()"));
    }
}
