package io.ltr8.bytes;

/**
 * Thrown by {@link BytesParser#parse} when the parser's options refuse the number of octets the text's code points say
 * it holds: a different type from {@link BytesSyntaxException} so that text not of the encoding and octets of the wrong
 * number are told apart. {@link #constraint()} names the option, {@link #bound()} is its value and {@link #count()} is
 * the number refused; the message is for reading, and may change.
 *
 * <p>The number is counted from the text's code points and padding and is judged first, so the text may be none of
 * the encoding, and no octet is decoded.
 */
public final class BytesConstraintException extends BytesParserException {

    private static final long serialVersionUID = 1L;

    /**
     * The option that refused the octets, in the order a parser judges them. A minor version may
     * add a constraint; a caller that matches every constraint keeps a default arm. A new kind of refusal, a new
     * subclass of {@link BytesParserException}, is a change a caller sees: it breaks a switch over that base with no
     * default.
     */
    public enum Constraint {

        /** Fewer octets than {@code minLength}. */
        MIN_LENGTH,

        /** More octets than {@code maxLength}, 16,777,216 unless it is set. */
        MAX_LENGTH,

        /** Other than {@code length} octets. */
        LENGTH
    }

    private final Constraint constraint;
    private final int count;
    private final long bound;

    BytesConstraintException(Constraint constraint, int count, long bound) {
        super(count + " octets by the text's code points " + switch (constraint) {
            case MIN_LENGTH -> "are fewer than minLength " + bound;
            case MAX_LENGTH -> "are more than maxLength " + bound;
            case LENGTH -> "are not length " + bound;
        });
        this.constraint = constraint;
        this.count = count;
        this.bound = bound;
    }

    /** The option that refused the octets. */
    public Constraint constraint() {
        return constraint;
    }

    /**
     * The number of octets refused, counted from the text's code points: what a text of the encoding holds. A character
     * beyond ASCII, which no encoding has, counts one, as every code point does; octets that are no UTF-8 count one
     * for each maximal subpart of an ill-formed sequence.
     */
    public int count() {
        return count;
    }

    /**
     * The value of the option {@link #constraint()} names: the least octets admitted for {@code MIN_LENGTH}, the most
     * for {@code MAX_LENGTH}, the one number for {@code LENGTH}. A {@code MAX_LENGTH} of 134,217,728, the most
     * {@code maxLength} may be set to, is one no option can move.
     */
    public long bound() {
        return bound;
    }
}
