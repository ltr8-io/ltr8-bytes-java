package io.ltr8.bytes;

/**
 * The four base encodings of RFC 4648. Each names an alphabet and a padding, which a {@link BytesFormat} reads text in
 * and writes octets as, {@link BytesEncoding#BASE64} unless its builder gives another; what each reads, and what it
 * refuses, is stated on its constant, and what they share in {@link io.ltr8.bytes}. Each also says how many octets a
 * text holds ({@link #count}) and how many characters octets are written in ({@link #textLength}), from their lengths
 * alone, so that an array can be sized before a read or a write.
 *
 * <p>A minor version may add an encoding; a caller that matches every encoding keeps a default arm.
 */
public enum BytesEncoding {

    /**
     * Base64, RFC 4648 §4: {@code A}-{@code Z}, {@code a}-{@code z}, {@code 0}-{@code 9}, {@code +} and {@code /}.
     * The text is a whole number of 4-character quanta, the last of them four characters of the alphabet, three and
     * {@code =}, or two and {@code ==}, and nothing follows the padding. The text is judged for its length, then
     * character by character from the left.
     */
    BASE64(4, "base64"),

    /**
     * Base64url, RFC 4648 §5: base64 with {@code -} and {@code _} in place of {@code +} and {@code /}, which it
     * refuses, read and written as {@link #BASE64} is, padding included.
     */
    BASE64URL(4, "base64url"),

    /**
     * Base32, RFC 4648 §6: {@code A}-{@code Z} and {@code 2}-{@code 7}, upper case only. The text is a whole number of
     * 8-character quanta, and the run of {@code =} that ends it is 0, 1, 3, 4 or 6 long; a {@code =} anywhere before
     * that run is a character outside the alphabet. The text is judged for its length, then for the run of padding
     * that ends it, then character by character from the left.
     */
    BASE32(8, "base32"),

    /**
     * Base16, RFC 4648 §8: {@code 0}-{@code 9} with {@code A}-{@code F} or {@code a}-{@code f}, in either case, mixed
     * included, written in lower case. The text has an even length and no padding. The text is judged for its
     * length, then character by character from the left.
     */
    BASE16(2, "base16");

    /** The characters of one quantum, which every text's length is a multiple of. */
    final int quantum;

    /** The encoding as a message names it. */
    final String label;

    BytesEncoding(int quantum, String label) {
        this.quantum = quantum;
        this.label = label;
    }

    /**
     * The number of octets the text over {@code [from, to)} holds if it is of this encoding, known from its length
     * and its padding alone, so that an array can be sized before the text is read; -1 where those already refuse
     * it. A text counted may still be refused when it is read. Its length is taken in UTF-16 units, the same as in
     * code points for any text of the encoding: a text where the two differ holds a surrogate pair, and is refused
     * whatever it counts.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public int count(CharSequence text, int from, int to) {
        return Rfc4648.count(this, text, from, to, false);
    }

    /** {@link #count(CharSequence, int, int)} of the ASCII octets of {@code text} over {@code [from, to)}. */
    public int count(byte[] text, int from, int to) {
        return Rfc4648.count(this, text, from, to, false);
    }

    /**
     * The number of characters {@code count} octets are written in, by a {@link BytesFormat}'s writes: a whole number of
     * quanta. A {@code long}, since the text of an array's octets can be longer than an array.
     *
     * @throws IllegalArgumentException if {@code count} is negative
     */
    public long textLength(int count) {
        if (count < 0) {
            throw new IllegalArgumentException("count is " + count + ", and no number of octets is negative");
        }
        return Rfc4648.textLength(this, count);
    }
}
