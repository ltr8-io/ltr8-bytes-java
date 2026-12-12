package io.ltr8.bytes;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

/**
 * {@link java.util.Base64}'s codecs, whose inner loops HotSpot compiles to vector code: the path base64 and base64url
 * take where it is the faster. A text it refuses is refused for {@link BytesSyntaxException.Reason#DECODER}, unless
 * its length in code points is wrong or is under {@link #SHORTEST} ({@link Rfc4648#refusedByTheJdk}).
 *
 * <p>Its verdicts are {@link Rfc4648}'s because, once the length is a whole number of quanta, the JDK's decoder accepts
 * exactly the texts that scanner accepts, to the same octets, its trailing bits ignored as the scanner ignores them.
 * Its one leniency, padding left off, is a length the caller has already refused.
 *
 * <p>The JDK decodes into the caller's array only where the octets are all of it. It decodes from index 0 alone, and
 * what it leaves after the octets it answers for is unstated: compiled to vector code, it may store a whole register
 * and count part of it, over what the caller keeps there. It encodes into the caller's array from index 0, and only
 * all of an array of octets; the room after the text stays as it was ({@code WriteTextTest} holds it). Anything else is
 * decoded or encoded into an array of the JDK's and copied across: an allocation the size of the result, which costs
 * less than the scan it saves at every length these paths are taken from.
 */
final class JdkBase64 {

    /**
     * The shortest text held in a {@code String} or a {@code StringBuilder}, in UTF-16 units, that is decoded by the
     * JDK rather than scanned, and the shortest in code points that is refused for
     * {@link BytesSyntaxException.Reason#DECODER}. The two lengths differ only in a text holding a surrogate pair,
     * which the JDK refuses, so a text is counted in code points once it is refused and never before.
     *
     * <p>Below 24 the copy the JDK needs costs what the scan it saves does. Measured on JDK 25, arm64, JIT warmed, MB/s
     * of octets, scanner against JDK: at 16 characters a {@code StringBuilder} 484 against 310 and a range of a
     * {@code String} 478 against 517; at 20, the JDK ahead for every kind; at 24, ahead by 1.4 to 2.8 times; from 256
     * octets, by 7 to 20 times.
     *
     * <p>A whole {@code String} read into an array with room after the octets pays for the JDK's array too, and is the
     * slower for it up to 44 characters: at 24, scanner 1,069 against 467, at 44, 918 against 723, at 48, 1,101 against
     * 1,817. The threshold is one for every entry point all the same, because it decides which texts are refused for
     * {@link BytesSyntaxException.Reason#DECODER}, and a reason does not turn on the room in the caller's array.
     */
    static final int SHORTEST = 24;

    /**
     * The shortest text held as octets that is decoded by the JDK: below it the octet scanner, which reads a whole
     * quantum at a time, is as fast as the JDK with the copy a range or an offset needs. Measured as above, into the
     * caller's array from offset 3: at 32 characters scanner 1,522 against 1,332, at 64 1,790 against 1,846, at 128
     * 1,962 against 2,274, at 256 2,108 against 3,272. A whole array of octets read into an array with room after them
     * takes the same copy, and crosses where a range does.
     */
    static final int SHORTEST_OCTETS = 64;

    /**
     * The fewest octets written by the JDK's encoder: below it, the copy a range or an offset needs costs what the
     * JDK saves. Measured as above, writer against JDK, from offset 3: at 16 octets 1,840 against 980, at 24 1,484
     * against 2,150, at 96 1,864 against 5,062.
     */
    static final int SHORTEST_WRITTEN = 24;

    private JdkBase64() {
    }

    /**
     * Whether the JDK decodes the text. Only a {@code String}'s or a {@code StringBuilder}'s characters reach it
     * faster than they are scanned: they are copied by the JDK's own array copy, where any other sequence's would be
     * copied one {@code charAt} at a time, which costs what the scan does.
     */
    static boolean decodes(BytesEncoding encoding, CharSequence text, int from, int to) {
        return base64(encoding) && to - from >= SHORTEST && (text instanceof String || text instanceof StringBuilder);
    }

    static boolean decodes(BytesEncoding encoding, int from, int to) {
        return base64(encoding) && to - from >= SHORTEST_OCTETS;
    }

    private static boolean base64(BytesEncoding encoding) {
        return encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL;
    }

    private static Base64.Decoder decoder(BytesEncoding encoding) {
        return encoding == BytesEncoding.BASE64 ? Base64.getDecoder() : Base64.getUrlDecoder();
    }

    /**
     * The octets of a {@code String}'s or a {@code StringBuilder}'s text whose length is a whole number of quanta, in
     * the array the JDK decodes them into, which is faster than decoding them into one made here; or, where the JDK
     * refuses them, null, or a {@link BytesSyntaxException} where {@code refuse}, for the reason
     * {@link Rfc4648#refusedByTheJdk} gives.
     */
    static byte[] decode(BytesEncoding encoding, CharSequence text, int from, int to, boolean refuse) {
        try {
            return decoder(encoding).decode(octets(text, from, to));
        } catch (IllegalArgumentException refused) {
            if (refuse) {
                long judged = Rfc4648.refusedByTheJdk(encoding, text, from, to);
                BytesSyntaxException.Reason reason = Rfc4648.reason(judged);
                throw reason == BytesSyntaxException.Reason.DECODER
                        ? new BytesSyntaxException(encoding, refused, text, from, to)
                        : new BytesSyntaxException(encoding, reason, Rfc4648.index(judged), text, from, to);
            }
            return null;
        }
    }

    /** {@link #decode(BytesEncoding, CharSequence, int, int, boolean)} of octets, each of them a character. */
    static byte[] decode(BytesEncoding encoding, byte[] text, int from, int to, boolean refuse) {
        try {
            // The JDK sizes the array it decodes into to the octets, so the buffer wraps all of it.
            return from == 0 && to == text.length ? decoder(encoding).decode(text)
                    : decoder(encoding).decode(ByteBuffer.wrap(text, from, to - from)).array();
        } catch (IllegalArgumentException refused) {
            if (refuse) {
                throw new BytesSyntaxException(encoding, refused, new Rfc4648.Octets(text), from, to);
            }
            return null;
        }
    }

    /**
     * Decodes a {@code String}'s or a {@code StringBuilder}'s text whose length is a whole number of quanta into
     * {@code destination} from {@code offset}, which has room for its {@code count} octets; the JDK's refusal, or
     * null. The refusal is returned and not thrown, so that a caller's function it is handed is called outside this
     * catch.
     */
    static IllegalArgumentException decode(BytesEncoding encoding, CharSequence text, int from, int to, int count,
            byte[] destination, int offset) {
        return decode(encoding, octets(text, from, to), count, destination, offset);
    }

    private static byte[] octets(CharSequence text, int from, int to) {
        String string = text instanceof String whole ? (from == 0 && to == whole.length() ? whole
                : whole.substring(from, to)) : ((StringBuilder) text).substring(from, to);
        // ISO-8859-1 maps a character beyond ASCII to an octet no alphabet holds, and one beyond U+00FF to '?',
        // which none holds either, so the decoder refuses each.
        return string.getBytes(StandardCharsets.ISO_8859_1);
    }

    /** {@link #decode(BytesEncoding, CharSequence, int, int, int, byte[], int)} of octets. */
    static IllegalArgumentException decode(BytesEncoding encoding, byte[] text, int from, int to, int count,
            byte[] destination, int offset) {
        if (from == 0 && to == text.length) {
            return decode(encoding, text, count, destination, offset);
        }
        try {
            ByteBuffer decoded = decoder(encoding).decode(ByteBuffer.wrap(text, from, to - from));
            System.arraycopy(decoded.array(), 0, destination, offset, decoded.remaining());
            return null;
        } catch (IllegalArgumentException refused) {
            return refused;
        }
    }

    private static IllegalArgumentException decode(BytesEncoding encoding, byte[] text, int count,
            byte[] destination, int offset) {
        try {
            // The JDK has no decode that refuses without throwing, so a refusal is caught: the price of its speed.
            if (offset == 0 && count == destination.length) {
                decoder(encoding).decode(text, destination);
            } else {
                byte[] decoded = decoder(encoding).decode(text);
                System.arraycopy(decoded, 0, destination, offset, decoded.length);
            }
            return null;
        } catch (IllegalArgumentException refused) {
            return refused;
        }
    }

    private static Base64.Encoder encoder(BytesEncoding encoding) {
        return encoding == BytesEncoding.BASE64 ? Base64.getEncoder() : Base64.getUrlEncoder();
    }

    /** The padded text of {@code [from, to)} of {@code octets}. */
    static String encode(BytesEncoding encoding, byte[] octets, int from, int to) {
        return encoder(encoding).encodeToString(from == 0 && to == octets.length ? octets
                : Arrays.copyOfRange(octets, from, to));
    }

    /** Writes the padded text of {@code [from, to)} of {@code octets} into {@code destination} from {@code at}. */
    static int encode(BytesEncoding encoding, byte[] octets, int from, int to, byte[] destination, int at) {
        if (from == 0 && to == octets.length && at == 0) {
            return encoder(encoding).encode(octets, destination);
        }
        ByteBuffer text = encoder(encoding).encode(ByteBuffer.wrap(octets, from, to - from));
        System.arraycopy(text.array(), 0, destination, at, text.remaining());
        return at + text.remaining();
    }
}
