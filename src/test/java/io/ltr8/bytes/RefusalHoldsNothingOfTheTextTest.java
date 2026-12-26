package io.ltr8.bytes;

import static io.ltr8.bytes.BytesEncoding.BASE16;
import static io.ltr8.bytes.BytesEncoding.BASE32;
import static io.ltr8.bytes.BytesEncoding.BASE64;
import static io.ltr8.bytes.BytesEncoding.BASE64URL;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * A refusal holds nothing of the text, and is safe to log: base64 is how keys and tokens travel. Its message states
 * the reason, the index and the text's length, and it has no cause, by every path, text and octets, syntax and
 * constraint, read and written, the JDK's decoder's among them. A refused write of octets holds none of them.
 */
class RefusalHoldsNothingOfTheTextTest {

    /**
     * Characters no message holds: upper-case letters but the {@code B} of {@code java.util.Base64} and the
     * {@code L} of {@code minLength}, and the characters that refuse a text. A refused text is made of them alone.
     */
    private static final String UNSAID = "ACDEFGHIJKMNOPQRSTUVWXYZ$=é";

    /** Refused texts of each encoding, by each reason a scan gives, and refused by the JDK's decoder and scanned. */
    private static final Map<BytesEncoding, List<String>> REFUSED = Map.of(
            BASE64, List.of("QZ$W", "QZX", "Q===", "QZ==QZXW", "QZéW", "QZXW".repeat(8) + "QZ$W",
                    "QZXW".repeat(16) + "QZ$W"),
            BASE64URL, List.of("QZ$W", "QZX", "Q===", "QZ==QZXW", "QZXW".repeat(16) + "QZ$W"),
            BASE32, List.of("QZXW$ZXW", "QZX", "QZXWQZ==", "QZXWéZXW"),
            BASE16, List.of("CD$F", "CDE", "CDéF"));

    @Test
    void noRefusalHoldsACharacterOfTheTextOrACause() {
        Set<Reason> reasons = EnumSet.noneOf(Reason.class);
        int refusals = 0;
        for (BytesEncoding encoding : BytesEncoding.values()) {
            BytesFormat fewest = Formats.builder(encoding).minLength(1_000).build();
            for (String text : REFUSED.get(encoding)) {
                for (RuntimeException refused : refusals(encoding, fewest, text)) {
                    assertNull(refused.getCause(), refused::getMessage);
                    assertEquals(0, refused.getSuppressed().length, refused::getMessage);
                    String message = refused.getMessage();
                    for (char c : text.toCharArray()) {
                        assertFalse(UNSAID.indexOf(c) >= 0 && message.indexOf(c) >= 0,
                                () -> encoding + " " + text + ": " + message);
                    }
                    if (refused instanceof BytesSyntaxException syntax) {
                        reasons.add(syntax.reason());
                    }
                    refusals++;
                }
            }
        }
        assertEquals(EnumSet.complementOf(EnumSet.of(Reason.DECODER)), reasons);
        assertEquals(456, refusals);
    }

    /**
     * A refused write is handed the octets or the text, and the library's own refusal holds nothing of either: not the
     * text the octets would be written as, nor their hex, nor the {@code String} refused for its count.
     */
    @Test
    void noRefusedWriteHoldsTheOctetsOrTheText() {
        byte[] octets = {(byte) 0xDE, (byte) 0xAD, (byte) 0xBE, (byte) 0xEF, 0x51, 0x5A};
        int refusals = 0;
        for (BytesEncoding encoding : BytesEncoding.values()) {
            BytesFormat fewest = Formats.builder(encoding).minLength(1_000).build();
            String written = Formats.text(encoding, octets);
            byte[] padded = new byte[octets.length + 4];
            System.arraycopy(octets, 0, padded, 2, octets.length);
            for (Executable write : List.<Executable>of(
                    () -> fewest.write(new StringBuilder(), octets),
                    () -> fewest.write(new StringBuilder(), padded, 2, 2 + octets.length),
                    () -> fewest.write(new byte[64], 0, octets, 0, octets.length),
                    () -> fewest.write(new byte[64], 3, padded, 2, 2 + octets.length),
                    () -> fewest.write(new StringBuilder(), written))) {
                BytesConstraintException refused = assertThrows(BytesConstraintException.class, write);
                assertNull(refused.getCause());
                String message = refused.getMessage();
                assertFalse(message.contains(written), message);
                assertFalse(message.toLowerCase(java.util.Locale.ROOT).contains("dead"), message);
                for (char c : written.toCharArray()) {
                    assertFalse(UNSAID.indexOf(c) >= 0 && message.indexOf(c) >= 0, () -> encoding + ": " + message);
                }
                refusals++;
            }
        }
        assertEquals(20, refusals);
    }

    @Test
    void aMessageStatesTheReasonTheIndexAndTheLengthAlone() {
        assertEquals("expected a base64 character at index 2", message(() -> Formats.of(BASE64).readBytes("QZ$W")));
        assertEquals("expected a base64 character at index 2", message(() -> Formats.of(BASE64).readBytes(bytes("QZ$W"), 0,
                4)));
        assertEquals("expected base64 in a multiple of 4 characters, found 3",
                message(() -> Formats.of(BASE64).readBytes("QZé")));
        assertEquals("padding that cannot end base64 at index 1", message(() -> Formats.of(BASE64).readBytes("Q===")));
        assertEquals("expected the end of the base64 after its padding, found more at index 4",
                message(() -> Formats.of(BASE64).readBytes("QZ==QZXW")));
        assertEquals("expected a base64 character at index 34",
                message(() -> Formats.of(BASE64).readBytes("QZXW".repeat(8) + "QZ$W")));
        assertEquals("3 octets by the text's code points are fewer than minLength 1000",
                message(() -> Formats.builder(BASE64).minLength(1_000).build().readBytes("QZ$W")));
    }

    private static String message(Executable parse) {
        return assertThrows(RuntimeException.class, parse).getMessage();
    }

    /**
     * {@code text} refused by every path: text and octets, whole, ranged and into an array, by its form and count, and
     * the write of it as a {@code String}.
     */
    private static List<RuntimeException> refusals(BytesEncoding encoding, BytesFormat fewest, String text) {
        String buffer = "xy" + text + "z";
        int to = 2 + text.length();
        byte[] octets = bytes(text);
        byte[] octetsBuffer = bytes(buffer);
        int octetsTo = octetsBuffer.length - 1;
        byte[] destination = new byte[text.length() + 8];
        List<RuntimeException> refused = new ArrayList<>();
        for (BytesFormat parser : List.of(Formats.builder(encoding).build(), fewest)) {
            for (Executable parse : List.<Executable>of(
                    () -> parser.readBytes(text),
                    () -> parser.readBytes(new StringBuilder(text)),
                    () -> parser.readBytes(CharBuffer.wrap(text)),
                    () -> parser.readBytes(buffer, 2, to),
                    () -> parser.readBytes(new StringBuilder(buffer), 2, to),
                    () -> parser.readBytes(octets, 0, octets.length),
                    () -> parser.readBytes(octetsBuffer, 2, octetsTo),
                    () -> parser.read(destination, 0, text, 0, text.length()),
                    () -> parser.read(destination, 3, buffer, 2, to),
                    () -> parser.read(destination, 0, octets, 0, octets.length),
                    () -> parser.read(destination, 3, octetsBuffer, 2, octetsTo),
                    () -> parser.write(new StringBuilder(), text))) {
                refused.add(assertThrows(RuntimeException.class, parse,
                        () -> encoding + " " + text + " was not refused"));
            }
        }
        return refused;
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
