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
 * constraint, the JDK's decoder's among them.
 */
class RefusalHoldsNothingOfTheTextTest {

    /**
     * Characters no message holds: upper-case letters but the {@code B} of {@code java.util.Base64} and the
     * {@code L} of {@code minLength}, and the characters that refuse a text. A refused text is made of them alone.
     */
    private static final String UNSAID = "ACDEFGHIJKMNOPQRSTUVWXYZ$=é";

    /** Refused texts of each encoding, by each reason a scan gives, and by the JDK's decoder. */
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
            BytesParser fewest = encoding.parser().minLength(1_000).build();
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
        assertEquals(EnumSet.allOf(Reason.class), reasons);
        assertEquals(418, refusals);
    }

    @Test
    void aMessageStatesTheReasonTheIndexAndTheLengthAlone() {
        assertEquals("expected a base64 character at index 2", message(() -> BASE64.parse("QZ$W")));
        assertEquals("expected a base64 character at index 2", message(() -> BASE64.parse(bytes("QZ$W"), 0, 4)));
        assertEquals("expected base64 in a multiple of 4 characters, found 3", message(() -> BASE64.parse("QZé")));
        assertEquals("padding that cannot end base64 at index 1", message(() -> BASE64.parse("Q===")));
        assertEquals("expected the end of the base64 after its padding, found more at index 4",
                message(() -> BASE64.parse("QZ==QZXW")));
        assertEquals("expected base64, which java.util.Base64 refuses",
                message(() -> BASE64.parse("QZXW".repeat(8) + "QZ$W")));
        assertEquals("3 octets by the text's code points are fewer than minLength 1000",
                message(() -> BASE64.parser().minLength(1_000).build().parse("QZ$W")));
    }

    private static String message(Executable parse) {
        return assertThrows(RuntimeException.class, parse).getMessage();
    }

    /** {@code text} refused by every path: text and octets, whole, ranged and into an array, by its form and count. */
    private static List<RuntimeException> refusals(BytesEncoding encoding, BytesParser fewest, String text) {
        String buffer = "xy" + text + "z";
        int to = 2 + text.length();
        byte[] octets = bytes(text);
        byte[] octetsBuffer = bytes(buffer);
        int octetsTo = octetsBuffer.length - 1;
        byte[] destination = new byte[text.length() + 8];
        List<RuntimeException> refused = new ArrayList<>();
        for (BytesParser parser : List.of(encoding.parser().build(), fewest)) {
            for (Executable parse : List.<Executable>of(
                    () -> parser.parse(text),
                    () -> parser.parse(new StringBuilder(text)),
                    () -> parser.parse(CharBuffer.wrap(text)),
                    () -> parser.parse(buffer, 2, to),
                    () -> parser.parse(new StringBuilder(buffer), 2, to),
                    () -> parser.parse(octets, 0, octets.length),
                    () -> parser.parse(octetsBuffer, 2, octetsTo),
                    () -> parser.parse(text, 0, text.length(), destination, 0, BytesRefusal.throwing()),
                    () -> parser.parse(buffer, 2, to, destination, 3, BytesRefusal.throwing()),
                    () -> parser.parse(octets, 0, octets.length, destination, 0, BytesRefusal.throwing()),
                    () -> parser.parse(octetsBuffer, 2, octetsTo, destination, 3, BytesRefusal.throwing()))) {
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
