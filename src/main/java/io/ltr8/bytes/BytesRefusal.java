package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.util.Objects;

/**
 * Answers a parse's refusal, given as arguments and not as an exception: what a parse calls in place of throwing, so
 * that the caller decides what a refusal is. It is given to a parser's builder ({@link BytesParser.Builder#reading})
 * beside the {@link BytesValue} that makes the value of a text admitted. Each method returns the parse's result or
 * throws: the caller's own exception, or a value the caller reads as refused. What it returns is not judged again.
 *
 * <p>Each method receives the sequence and the range the parse was given, so that a function capturing nothing
 * serves every call and a refusal it answers builds no exception. A refusal of octets still makes the view of them
 * it is handed, and one {@link java.util.Base64} refused costs that decoder's exception, and its copy of text held as
 * characters; the README's table of what a parse allocates gives each figure. The sequence must not be retained
 * past the call. Every method is the caller's to answer, and none throws unless the caller's does: every parser has a
 * limit on the number of octets, whatever its options, so a refusal that answered only {@link #syntax} would be
 * thrown at for a long text. {@link #of} makes a refusal of one function for each kind, and answers {@link #decoder}
 * with the syntax one; {@link #throwing()} is the refusal a parser has unless it is built with another.
 *
 * @param <T> the value the parse returns
 */
public interface BytesRefusal<T> {

    /**
     * Answers text over {@code [from, to)} of {@code text} that is not of {@code encoding}.
     *
     * @param reason what was wrong, as {@link BytesSyntaxException#reason()} says it
     * @param index where, as {@link BytesSyntaxException#index()} says it: into {@code text}, not into the range
     * @return the parse's result
     */
    T syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index);

    /**
     * Answers text that {@link java.util.Base64} judged and refused, as {@link Reason#DECODER} says, which names no
     * index. The JDK's exception is not given, since its message names a character of the text.
     *
     * @return the parse's result
     */
    T decoder(CharSequence text, int from, int to, BytesEncoding encoding);

    /**
     * Answers a text whose number of octets the parser's options refuse: the size of the text over {@code [from, to)} of
     * {@code text} says it holds {@code count} octets, which break {@code constraint}, whose option is {@code limit}: the
     * first option in judging order they break. It is judged before the form, so the text may be none of the encoding.
     * Nothing of an ASCII text is written to the caller's array first; a refusal that accepts the octets reads them
     * through a parser that admits them.
     *
     * @return the parse's result
     */
    T constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit);

    /** {@link BytesRefusal#syntax} as a function of its own, for {@link #of}. */
    @FunctionalInterface
    interface SyntaxFunction<T> {

        /** As {@link BytesRefusal#syntax}. */
        T syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index);
    }

    /** {@link BytesRefusal#constraint} as a function of its own, for {@link #of}. */
    @FunctionalInterface
    interface ConstraintFunction<T> {

        /** As {@link BytesRefusal#constraint}. */
        T constraint(CharSequence text, int from, int to, Constraint constraint, int count, long limit);
    }

    /**
     * The refusal that answers text not of the encoding with {@code syntax}, the JDK decoder's refusal among it as
     * {@link Reason#DECODER} at index -1, and octets the options refuse with {@code constraint}.
     *
     * @throws NullPointerException if a function is null
     */
    static <T> BytesRefusal<T> of(SyntaxFunction<T> syntax, ConstraintFunction<T> constraint) {
        Objects.requireNonNull(syntax, "syntax");
        Objects.requireNonNull(constraint, "constraint");
        return new BytesRefusal<>() {
            @Override
            public T syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
                return syntax.syntax(text, from, to, encoding, reason, index);
            }

            @Override
            public T decoder(CharSequence text, int from, int to, BytesEncoding encoding) {
                return syntax.syntax(text, from, to, encoding, Reason.DECODER, -1);
            }

            @Override
            public T constraint(CharSequence text, int from, int to, Constraint broken, int count, long limit) {
                return constraint.constraint(text, from, to, broken, count, limit);
            }
        };
    }

    /**
     * The refusal of a parser built without {@link BytesParser.Builder#reading}: it throws a
     * {@link BytesSyntaxException} for text not of the encoding and a {@link BytesConstraintException} for octets the
     * options refuse, each with the reason, index, constraint, count and message {@link BytesEncoding#parse} gives,
     * and returns nothing, so it serves a parser of any value.
     */
    @SuppressWarnings("unchecked")
    static <T> BytesRefusal<T> throwing() {
        return (BytesRefusal<T>) ThrowingRefusal.INSTANCE;
    }
}
