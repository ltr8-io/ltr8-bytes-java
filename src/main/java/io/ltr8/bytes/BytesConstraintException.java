package io.ltr8.bytes;

/**
 * Thrown by a {@link BytesFormat}'s read when its options refuse the number of octets the text's code points say
 * it holds, and by its write when they refuse the number of octets written: a different type from
 * {@link BytesSyntaxException} so that text not of the encoding and octets of the wrong number are told apart. {@link
 * #constraint()} names the option, {@link #bound()} is its value and {@link #count()} is the number refused; the message is
 * for reading, and may change.
 *
 * <p>The number is counted from the text's code points and padding and is judged first, so the text may be none of
 * the encoding, and no octet is decoded.
 */
public final class BytesConstraintException extends BytesParserException {

    /**
     * The option that refused the octets, in the order a format judges them. Every member is a bound on the number of
     * octets, so each reaches a caller through the {@code length} method of {@link BytesFormat.ReadRefusal} and of
     * {@link BytesFormat.WriteRefusal}, with the figure its accessor answers, and through {@link #constraint()}. A minor
     * version may add a constraint; a caller that matches every constraint keeps a default arm. A new kind of refusal, a
     * new subclass of {@link BytesParserException}, is a change a caller sees: it breaks a switch over that base with no
     * default.
     */
    public enum Constraint {

        /** Fewer octets than {@code minLength}. */
        MIN_LENGTH,

        /** More octets than {@code maxLength}: 16,777,216 unless it is set, or 134,217,728 where {@code length} is. */
        MAX_LENGTH,

        /**
         * Other than {@code length} octets. It is not {@link BytesSyntaxException.Reason#LENGTH}, a text whose length
         * is not a whole number of quanta.
         */
        LENGTH
    }

    private final Constraint constraint;
    private final long count;
    private final long bound;

    /** A refusal of a text's count, of a read or of a write of a {@code String}: the octets its code points hold. */
    BytesConstraintException(Constraint constraint, long count, long bound) {
        this(false, constraint, count, bound);
    }

    /**
     * A refusal whose message names what was counted: a text's code points, or, where {@code written}, the octets a
     * write of octets was to write. The message is made in one concatenation, as a read's always was, so that a
     * refusal allocates no more.
     */
    private BytesConstraintException(boolean written, Constraint constraint, long count, long bound) {
        super(count + (written ? " octets to write " : " octets by the text's code points ") + switch (constraint) {
            case MIN_LENGTH -> "are fewer than minLength " + bound;
            case MAX_LENGTH -> "are more than maxLength " + bound;
            case LENGTH -> "are not length " + bound;
        });
        this.constraint = constraint;
        this.count = count;
        this.bound = bound;
    }

    /** A write of octets' refusal, of the octets it was to write. */
    static BytesConstraintException written(Constraint constraint, long count, long bound) {
        return new BytesConstraintException(true, constraint, count, bound);
    }

    /** The option that refused the octets. */
    public Constraint constraint() {
        return constraint;
    }

    /**
     * The number of octets refused. Of a read, and of a write of a {@code String}, it is counted from the text's code
     * points: what a text of the encoding holds. Of a write of octets, it is the number given. A character
     * beyond ASCII, which no encoding has, counts one, as every code point does; octets that are no UTF-8 count one
     * for each maximal subpart of an ill-formed sequence.
     */
    public long count() {
        return count;
    }

    /**
     * The value of the option {@link #constraint()} names: the least octets admitted for {@code MIN_LENGTH}, the most
     * for {@code MAX_LENGTH}, the one number for {@code LENGTH}. A {@code MAX_LENGTH} refusal whose {@code bound()} is
     * the format's {@link BytesFormat#maxLengthCeiling()} cannot be moved by raising the option.
     */
    public long bound() {
        return bound;
    }
}
