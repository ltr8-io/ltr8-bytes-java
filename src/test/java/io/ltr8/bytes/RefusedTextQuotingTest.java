package io.ltr8.bytes;

import static io.ltr8.bytes.BytesEncoding.BASE16;
import static io.ltr8.bytes.BytesEncoding.BASE64;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.unicode.units.Quote;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * A refusal's message quotes the text by ltr8-unicode-units' quotation, and holds nothing more of it: no character
 * past the quotation's 40 code points, by any path, the JDK's decoder's among them.
 */
class RefusedTextQuotingTest {

    /**
     * Controls (U+0007, U+0085), a format character beyond the Basic Multilingual Plane (U+E0001) and in it
     * (U+200B), the separators, a lone high and a lone low surrogate, and the Hangul fillers, which are default
     * ignorable: each escaped. U+00E9 is written as it is.
     */
    private static final String MIXED = "\u0007\u0085\u200B\uDB40\uDC01\u2028\u2029\uD800\u115F\u3164\uFFA0"
            + "\uDC00\u00E9";

    private static final String QUOTED = "\"\\u0007\\u0085\\u200B\\u{E0001}\\u2028\\u2029\\uD800\\u115F\\u3164"
            + "\\uFFA0\\uDC00\u00E9\"";

    @Test
    void aRefusedTextIsQuotedByTheUnitsQuotation() {
        assertEquals(QUOTED, Quote.of(MIXED));
        for (String message : messages(MIXED)) {
            assertTrue(message.endsWith(" in " + QUOTED), message);
        }
    }

    @Test
    void octetsAreQuotedAsTheTextUtf8DecodesThemTo() {
        byte[] octets = {'T', 'W', 'F', (byte) 0xE2, (byte) 0x82};
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class,
                () -> BASE64.parse(octets, 0, octets.length));
        assertEquals("expected a base64 character at index 3 in \"TWF\uFFFD\"", refused.getMessage());
        byte[] accented = "TQ\u00E9".getBytes(StandardCharsets.UTF_8);
        refused = assertThrows(BytesSyntaxException.class, () -> BASE64.parse(accented, 0, accented.length));
        assertEquals("expected base64 in a multiple of 4 characters, found 3 in \"TQ\u00E9\"", refused.getMessage());
    }

    /**
     * The text is refused after its 40th code point, where its characters are of none of the first 40: the message
     * names the index and the quotation, and none of those characters, by the scanner and by the JDK's decoder.
     */
    @Test
    void aMessageHoldsNothingOfTheTextBeyondTheQuotation() {
        String text = "A".repeat(44) + "*-_~";
        byte[] octets = text.getBytes(StandardCharsets.US_ASCII);
        byte[] longOctets = ("A".repeat(64) + "*-_~").getBytes(StandardCharsets.US_ASCII);
        List<String> messages = new ArrayList<>();
        for (Executable parse : List.<Executable>of(
                () -> BASE64.parse(text),
                () -> BASE64.parse(new StringBuilder(text)),
                () -> BASE64.parse(CharBuffer.wrap(text)),
                () -> BASE64.parse(octets, 0, octets.length),
                () -> BASE64.parse(longOctets, 0, longOctets.length),
                () -> BytesParser.BASE64.parse(text, 0, text.length(), new byte[36], 0, BytesRefusal.throwing()),
                () -> BASE16.parse("4d".repeat(22) + "*-_~"))) {
            messages.add(assertThrows(BytesSyntaxException.class, parse).getMessage());
        }
        for (String message : messages) {
            String rest = message.substring(0, message.lastIndexOf(" in \""));
            for (char c : "*-_~".toCharArray()) {
                assertFalse(rest.indexOf(c) >= 0, message);
            }
            assertTrue(message.endsWith("...\""), message);
        }
        String decoder = "expected base64, which java.util.Base64 refuses in \"" + "A".repeat(40) + "...\"";
        assertEquals(decoder, messages.get(0));
        assertEquals(decoder, messages.get(4));
    }

    private static List<String> messages(String text) {
        return List.of(assertThrows(BytesSyntaxException.class, () -> BASE64.parse(text)).getMessage(),
                assertThrows(BytesSyntaxException.class, () -> BASE64.parse(CharBuffer.wrap(text))).getMessage(),
                assertThrows(BytesSyntaxException.class,
                        () -> BASE64.parse(CharBuffer.wrap("xy" + text + "z"), 2, 2 + text.length())).getMessage());
    }
}
