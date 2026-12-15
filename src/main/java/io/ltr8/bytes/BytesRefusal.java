package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.util.Objects;

/**
 * Answers a refusal of a parse into the caller's array, given as arguments and not as an exception: what the parse
 * calls in place of throwing, so that the caller decides what a refusal is. Each method returns the parse's result
 * or throws: the caller's own exception, or an index the caller reads as refused, such as -1. What it returns is not
 * judged again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing
 * serves every call and nothing is allocated for a refusal it handles. The sequence must not be retained past the
 * call. {@link #syntax} and {@link #constraint} are both required, since every parser has a limit on the number of
 * octets, whatever its options: {@link #of} makes a refusal of one function for each. {@link #throwing()} is the
 * refusal whose exceptions are those {@link BytesParser#parse(CharSequence)} throws.
 */
public interface BytesRefusal {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not of {@code encoding}.
     *
     * @param reason what was wrong, as {@link BytesSyntaxException#reason()} says it
     * @param index where, as {@link BytesSyntaxException#index()} says it: into {@code text}, not into the range
     * @return the parse's result
     */
    int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index);

    /**
     * Answers text that {@link java.util.Base64} judged and refused, as {@link Reason#DECODER} says. The JDK's
     * exception is not given, since its message names a character of the text. Unless overridden, it is
     * {@link #syntax} of {@link Reason#DECODER} at index -1.
     *
     * @return the parse's result
     */
    default int decoder(CharSequence text, int from, int to, BytesEncoding encoding) {
        return syntax(text, from, to, encoding, Reason.DECODER, -1);
    }

    /**
     * Answers a text whose number of octets the parser's options refuse: the size of the text over {@code [from, to)} of
     * {@code text} says it holds {@code count} octets, which break {@code constraint}, whose option is {@code limit}: the
     * first option in judging order they break. It is judged before the form, so the text may be none of the encoding.
     * Nothing of an ASCII text is written to the caller's array first; a refusal that accepts the octets reads them
     * through a parser that admits them.
     *
     * @return the parse's result
     */
    int constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit);

    /** {@link BytesRefusal#syntax} as a function of its own, for {@link #of}. */
    @FunctionalInterface
    interface SyntaxFunction {

        /** As {@link BytesRefusal#syntax}. */
        int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index);
    }

    /** {@link BytesRefusal#constraint} as a function of its own, for {@link #of}. */
    @FunctionalInterface
    interface ConstraintFunction {

        /** As {@link BytesRefusal#constraint}. */
        int constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit);
    }

    /**
     * The refusal that answers text not of the encoding with {@code syntax}, the JDK decoder's refusal among it, and
     * octets the options refuse with {@code constraint}.
     */
    static BytesRefusal of(SyntaxFunction syntax, ConstraintFunction constraint) {
        Objects.requireNonNull(syntax, "syntax");
        Objects.requireNonNull(constraint, "constraint");
        return new BytesRefusal() {
            @Override
            public int syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
                return syntax.syntax(text, from, to, encoding, reason, index);
            }

            @Override
            public int constraint(CharSequence text, int from, int to, Constraint broken, int count, long limit) {
                return constraint.constraint(text, from, to, broken, count, limit);
            }
        };
    }

    /**
     * The refusal that throws a {@link BytesSyntaxException} for text not of the encoding and a
     * {@link BytesConstraintException} for octets the options refuse, each with the reason, index, constraint,
     * count and message {@link BytesParser#parse(CharSequence)} gives, and returns nothing.
     */
    static BytesRefusal throwing() {
        return ThrowingRefusal.INSTANCE;
    }
}
