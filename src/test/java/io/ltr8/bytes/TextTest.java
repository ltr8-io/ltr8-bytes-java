package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Octets written and read back to themselves, whole and as a range, and the arrays each side keeps to itself. */
class TextTest {

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void everyLengthToSixtyFourReadsBackToItsOctets(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal());
        for (int count = 0; count <= 64; count++) {
            for (int n = 0; n < 40; n++) {
                byte[] octets = new byte[count];
                random.nextBytes(octets);
                String text = Formats.text(encoding, octets);
                assertEquals(0, text.length() % encoding.quantum);
                assertArrayEquals(octets, Formats.of(encoding).readBytes(text));
                assertArrayEquals(octets, ConfigurableParserTest.readyMade(encoding).readBytes(text));
            }
        }
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aRangeOfOctetsIsWrittenAsTheOctetsItHolds(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 7);
        byte[] buffer = new byte[40];
        random.nextBytes(buffer);
        for (int from = 0; from <= buffer.length; from += 3) {
            for (int to = from; to <= buffer.length; to += 5) {
                assertEquals(Formats.text(encoding, Arrays.copyOfRange(buffer, from, to)), Formats.text(encoding, buffer,
                        from, to));
            }
        }
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void eachReadReturnsANewArray(BytesEncoding encoding) {
        String text = Formats.text(encoding, new byte[] {1, 2, 3});
        byte[] first = Formats.of(encoding).readBytes(text);
        first[0] = 9;
        assertArrayEquals(new byte[] {1, 2, 3}, Formats.of(encoding).readBytes(text));
        assertNotSame(Formats.of(encoding).readBytes(""), Formats.of(encoding).readBytes(""));
    }

    @Test
    void aRangeOutsideTheOctetsIsRefusedAtEntry() {
        byte[] octets = new byte[4];
        BytesFormat format = Formats.of(BytesEncoding.BASE64);
        StringBuilder sink = new StringBuilder();
        assertThrows(IndexOutOfBoundsException.class, () -> format.write(sink, octets, 3, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> format.write(sink, octets, 0, 5));
        assertThrows(IndexOutOfBoundsException.class, () -> format.write(sink, octets, -1, 2));
        assertEquals("octets", assertThrows(NullPointerException.class,
                () -> Formats.of(BytesEncoding.BASE32).write(sink, (byte[]) null)).getMessage());
        assertEquals("", sink.toString());
    }

    @Test
    void base32AndBase16AreWrittenInTheirOwnCase() {
        byte[] octets = {(byte) 0xDE, (byte) 0xAD, (byte) 0xBE, (byte) 0xEF};
        assertEquals("deadbeef", Formats.text(BytesEncoding.BASE16, octets));
        assertEquals("32W353Y=", Formats.text(BytesEncoding.BASE32, octets));
        assertEquals("3q2+7w==", Formats.text(BytesEncoding.BASE64, octets));
        assertEquals("3q2-7w==", Formats.text(BytesEncoding.BASE64URL, octets));
    }

    /** RFC 4648 §3.5's non-canonical bits are read and dropped, and written back canonical. */
    @Test
    void nonCanonicalTrailingBitsAreReadAndWrittenCanonical() {
        assertArrayEquals(new byte[] {0x4D}, Formats.of(BytesEncoding.BASE64).readBytes("TR=="));
        assertEquals("TQ==", Formats.text(BytesEncoding.BASE64, Formats.of(BytesEncoding.BASE64).readBytes("TR==")));
        assertArrayEquals(new byte[] {0x4D, 0x61}, Formats.of(BytesEncoding.BASE64).readBytes("TWF="));
        assertArrayEquals(new byte[] {0x66}, Formats.of(BytesEncoding.BASE32).readBytes("MZ======"));
        assertEquals("MY======", Formats.text(BytesEncoding.BASE32, Formats.of(BytesEncoding.BASE32).readBytes("MZ======")));
    }
}
