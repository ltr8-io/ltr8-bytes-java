package io.ltr8.bytes;

/**
 * Thrown by {@link BytesParser#parse} when the parser's options refuse the number of octets the text's size says it
 * holds: a different type from {@link BytesSyntaxException} so that text not of the encoding and octets of the wrong
 * number are told apart. {@link #constraint()} names the option and {@link #count()} is the number refused; the message
 * is for reading, and may change.
 *
 * <p>The number is counted from the text's size and padding and is judged first, so the text may be none of the encoding,
 * and no octet is decoded.
 */
public final class BytesConstraintException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    /**
     * The option that refused the octets, in the order a parser judges them. A minor version may
     * add a constraint; a caller that matches every constraint keeps a default arm.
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

    BytesConstraintException(Constraint constraint, int count, long limit) {
        super(count + " octets by the text's size " + switch (constraint) {
            case MIN_LENGTH -> "are fewer than minLength " + limit;
            case MAX_LENGTH -> "are more than maxLength " + limit;
            case LENGTH -> "are not length " + limit;
        });
        this.constraint = constraint;
        this.count = count;
    }

    /** The option that refused the octets. */
    public Constraint constraint() {
        return constraint;
    }

    /**
     * The number of octets refused, counted from the text's size: what a text of the encoding holds. A character beyond
     * ASCII, which no encoding has, counts as many as its UTF-8 has bytes.
     */
    public int count() {
        return count;
    }
}
