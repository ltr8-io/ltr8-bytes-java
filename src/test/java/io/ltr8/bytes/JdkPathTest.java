package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * {@link JdkBase64} decodes exactly the texts {@link Rfc4648}'s scanner accepts, to the same octets, at every length
 * that is a whole number of quanta, so a read is the same whichever of the two takes it. Then every read of a text
 * long enough to be decoded by the JDK, of every kind of sequence, reads as {@link LegacyBytesCodec} read it, to
 * lengths {@link EquivalenceTest} does not reach.
 */
class JdkPathTest {

    private static final String POOL = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/-_="
            + " \t\r\n.,:!$?@\u0000\u007f\u0080\u0085\u00a0éÿĀ\u2028中\ufeffＡ"
            + "😀";

    /** Valid texts on both sides of the threshold, and every single-character change of each. */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void theJdkAcceptsWhatTheScannerAcceptsAfterEveryChange(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 71);
        for (int count = 0; count <= 60; count++) {
            byte[] octets = new byte[count];
            random.nextBytes(octets);
            for (String text : variants(Formats.text(encoding, octets), random)) {
                assertSameDecode(encoding, text);
                assertReadsAsTheOldRead(encoding, text);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void theJdkAcceptsWhatTheScannerAcceptsInAFuzz(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 73);
        String alphabet = EquivalenceTest.alphabetOf(encoding) + "=";
        for (int n = 0; n < 60_000; n++) {
            int length = 4 * random.nextInt(48);
            String text = random.nextInt(3) == 0 ? EquivalenceTest.randomText(random, length, POOL)
                    : EquivalenceTest.randomText(random, length, alphabet);
            // A valid text ends in up to two '=' far more often than a random one does.
            if (random.nextBoolean() && length >= 4) {
                int pads = random.nextInt(3);
                text = text.substring(0, length - pads).replace('=', 'A') + "=".repeat(pads);
            }
            assertSameDecode(encoding, text);
            assertReadsAsTheOldRead(encoding, text);
        }
    }

    /** Every count of padding before and after data that crosses the threshold. */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void everyCountOfPaddingAroundTheThreshold(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 79);
        String alphabet = EquivalenceTest.alphabetOf(encoding);
        for (int length = JdkBase64.SHORTEST - 8; length <= JdkBase64.SHORTEST + 8; length += 4) {
            for (int pads = 0; pads <= 6; pads++) {
                String data = EquivalenceTest.randomText(random, length - pads, alphabet);
                for (String text : List.of(data + "=".repeat(pads), "=".repeat(pads) + data,
                        data.substring(0, data.length() / 2) + "=".repeat(pads) + data.substring(data.length() / 2))) {
                    assertSameDecode(encoding, text);
                    assertReadsAsTheOldRead(encoding, text);
                }
            }
        }
    }

    @Test
    void eachArrayReturnedIsNewAndTheTextIsUnchanged() {
        String text = Formats.text(BytesEncoding.BASE64, new byte[300]);
        StringBuilder builder = new StringBuilder(text);
        byte[] first = Formats.of(BytesEncoding.BASE64).readBytes(text);
        byte[] second = Formats.of(BytesEncoding.BASE64).readBytes(text);
        assertNotSame(first, second);
        first[0] = 1;
        assertArrayEquals(new byte[300], Formats.of(BytesEncoding.BASE64).readBytes(text));
        assertArrayEquals(new byte[300], Formats.of(BytesEncoding.BASE64).readBytes(builder));
        assertEquals(Formats.text(BytesEncoding.BASE64, new byte[300]), text);
        assertEquals(text, builder.toString());
    }

    /**
     * {@link JdkBase64} decodes where the scanner accepts, and to the same octets, over a whole {@code String}, a range
     * of one and a range of a {@code StringBuilder}, and over the octets of each, whole and ranged, into an array from
     * its start and from an offset, at every length, the thresholds aside.
     */
    private static void assertSameDecode(BytesEncoding encoding, String text) {
        int count = Rfc4648.count(encoding, text, 0, text.length(), false);
        if (count < 0) {
            return;
        }
        byte[] scanned = new byte[count];
        String hex = Rfc4648.scan(encoding, text, 0, text.length(), scanned, 0, false) == Rfc4648.ADMITTED
                ? HexFormat.of().formatHex(scanned) : null;
        assertEquals(hex != null, Rfc4648.admits(encoding, ascii(text), 0, text.length(), null, 0), text);
        String buffer = "é=" + text + "=A";
        for (CharSequence sequence : List.<CharSequence>of(text, buffer, new StringBuilder(buffer))) {
            int from = sequence == text ? 0 : 2;
            for (int offset : new int[] {0, 3}) {
                byte[] decoded = new byte[offset + count];
                boolean admitted = JdkBase64.decode(encoding, sequence, from, from + text.length(), count, decoded,
                        offset);
                assertEquals(hex, !admitted ? null
                        : HexFormat.of().formatHex(decoded, offset, decoded.length),
                        () -> encoding + " " + sequence.getClass().getSimpleName() + " \"" + text + "\"");
                byte[] octets = ascii(sequence.toString());
                byte[] fromOctets = new byte[offset + count];
                admitted = JdkBase64.decode(encoding, octets, from, from + text.length(), count, fromOctets,
                        offset);
                assertEquals(hex, !admitted ? null
                        : HexFormat.of().formatHex(fromOctets, offset, fromOctets.length),
                        () -> encoding + " octets \"" + text + "\"");
            }
        }
    }

    /** An octet for each character: one beyond U+00FF is {@code ?}, which no alphabet holds either. */
    private static byte[] ascii(String text) {
        byte[] octets = new byte[text.length()];
        for (int i = 0; i < octets.length; i++) {
            char c = text.charAt(i);
            octets[i] = (byte) (c > 0xFF ? '?' : c);
        }
        return octets;
    }

    /** Each kind of sequence, whole and ranged, reads as the old read, through every entry point. */
    private static void assertReadsAsTheOldRead(BytesEncoding encoding, String text) {
        String expected;
        try {
            expected = HexFormat.of().formatHex(LegacyBytesCodec.decode(encoding, text));
        } catch (LegacyBytesCodec.Refused e) {
            expected = "refused: " + e.getMessage();
        }
        String buffer = "x=" + text + "==";
        int from = 2;
        int to = from + text.length();
        for (String read : List.of(outcome(encoding, text, 0, () -> Formats.of(encoding).readBytes(text)),
                outcome(encoding, text, from, () -> Formats.of(encoding).readBytes(buffer, from, to)),
                outcome(encoding, text, 0, () -> Formats.of(encoding).readBytes(new StringBuilder(text))),
                outcome(encoding, text, from, () -> Formats.of(encoding).readBytes(new StringBuilder(buffer), from, to)),
                outcome(encoding, text, from, () -> Formats.of(encoding).readBytes(CharBuffer.wrap(buffer), from, to)))) {
            LegacyBytesCodec.assertSameOutcome(expected, read, text, () -> text);
        }
        boolean admitted = !expected.startsWith("refused: ");
        assertEquals(admitted, Formats.of(encoding).isValid(buffer, from, to), text);
        assertEquals(admitted ? expected : null, Formats.of(encoding).tryReadBytes(buffer, from,
                to).map(HexFormat.of()::formatHex)
                .orElse(null), text);
    }

    private static String outcome(BytesEncoding encoding, String text, int from, Supplier<byte[]> parse) {
        try {
            return HexFormat.of().formatHex(parse.get());
        } catch (BytesSyntaxException e) {
            BytesSyntaxException unshifted = e.index() < 0 ? e
                    : new BytesSyntaxException(encoding, e.reason(), e.index() - from, text, 0, text.length());
            return "refused: " + LegacyBytesCodec.words(encoding, unshifted, text);
        }
    }

    private static List<String> variants(String valid, Random random) {
        String replacements = POOL;
        Set<String> texts = new LinkedHashSet<>();
        texts.add(valid);
        for (int at = 0; at <= valid.length(); at++) {
            String before = valid.substring(0, at);
            String after = valid.substring(at);
            texts.add(before + "=" + after);
            texts.add(before + "==" + after);
            texts.add(before + "\r\n" + after);
            if (at < valid.length()) {
                String rest = valid.substring(at + 1);
                texts.add(before + rest);
                for (int n = 0; n < 4; n++) {
                    texts.add(before + replacements.charAt(random.nextInt(replacements.length())) + rest);
                }
            }
        }
        int last = valid.length() - 1;
        while (last >= 0 && valid.charAt(last) == '=') {
            last--;
        }
        if (last >= 0) {
            for (char c : EquivalenceTest.alphabetOf(BytesEncoding.BASE64).toCharArray()) {
                texts.add(valid.substring(0, last) + c + valid.substring(last + 1));
            }
        }
        return new ArrayList<>(texts);
    }
    /**
     * Where {@link java.util.Base64} refuses a text the library's scan admits, which no JDK is known to do, the scan's
     * verdict stands and the text is read by it. The format's handler of the JDK's refusal is called here as the
     * catch of the JDK's exception calls it, for every holder, into a new array and into the caller's from an offset
     * that is not 0, through a value that holds the array, the range and the octets it is handed.
     *
     * <p>No real text reaches the handler's four callers in {@link BytesFormat} with a text the scan admits: the JDK
     * refuses none, and a seam that made it refuse would put a field and a branch on every ordinary read. Those
     * callers pass the destination and the value function, so this test does not hold that they pass them; every test
     * of a text the JDK refuses goes through all four, and holds what they pass for a refusal.
     */
    @ParameterizedTest
    @EnumSource(value = BytesEncoding.class, names = {"BASE64", "BASE64URL"})
    void aTextTheScanAdmitsIsReadByItWhereTheJdkRefusesIt(BytesEncoding encoding) {
        byte[] octets = new byte[47];
        new Random(54).nextBytes(octets);
        String padded = Formats.text(encoding, octets);
        BytesValue<Handed> handed = (array, from, to) -> new Handed(array, from, to, Arrays.copyOfRange(array, from, to));
        for (BytesFormat parser : List.of(Formats.builder(encoding).build(),
                Formats.builder(encoding).allowMissingPadding(true).build())) {
            List<String> texts = parser.allowMissingPadding() ? List.of(padded, padded.replace("=", "")) : List.of(padded);
            for (String text : texts) {
                String buffer = "xy" + text + "z";
                int from = 2;
                int to = from + text.length();
                byte[] ascii = buffer.getBytes(StandardCharsets.US_ASCII);
                List<Supplier<Handed>> fresh = new ArrayList<>();
                for (CharSequence held : List.of(buffer, new StringBuilder(buffer), CharBuffer.wrap(buffer))) {
                    fresh.add(() -> (Handed) parser.hostRefused(held, from, to, null, 0, handed));
                }
                fresh.add(() -> (Handed) parser.hostRefused(ascii, from, to, null, 0, handed));
                for (Supplier<Handed> read : fresh) {
                    Handed value = read.get();
                    assertEquals(List.of(0, octets.length, octets.length), List.of(value.from, value.to,
                            value.array.length), text);
                    assertArrayEquals(octets, value.octets, text);
                }
                List<byte[]> intos = new ArrayList<>();
                List<Supplier<Handed>> into = new ArrayList<>();
                for (CharSequence held : List.of(buffer, new StringBuilder(buffer), CharBuffer.wrap(buffer))) {
                    byte[] destination = new byte[octets.length + 5];
                    intos.add(destination);
                    into.add(() -> (Handed) parser.hostRefused(held, from, to, destination, 3, handed));
                }
                byte[] destination = new byte[octets.length + 5];
                intos.add(destination);
                into.add(() -> (Handed) parser.hostRefused(ascii, from, to, destination, 3, handed));
                for (int i = 0; i < into.size(); i++) {
                    Handed value = into.get(i).get();
                    byte[] array = intos.get(i);
                    assertSame(array, value.array, text);
                    assertEquals(List.of(3, 3 + octets.length), List.of(value.from, value.to), text);
                    assertArrayEquals(octets, value.octets, text);
                    assertEquals(0, array[0] | array[1] | array[2] | array[octets.length + 3] | array[octets.length + 4]);
                }
            }
            String refused = padded.substring(0, 30) + "$" + padded.substring(31);
            BytesSyntaxException e = assertThrows(BytesSyntaxException.class, () -> parser.hostRefused(refused, 0,
                    refused.length(), null, 0, handed));
            assertEquals(List.of(BytesSyntaxException.Reason.CHARACTER, 30), List.of(e.reason(), e.index()));
        }
    }

    /** What a value function was handed: the array, the range, and a copy of the octets in the range then. */
    private record Handed(byte[] array, int from, int to, byte[] octets) {
    }
}
