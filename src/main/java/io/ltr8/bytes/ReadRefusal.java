package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;

/**
 * What a read of a {@link BytesFormat} throws in place of the octets of a text it refuses: the format is built with one
 * ({@link BytesFormat.Builder#readRefusal}), and throws what it answers, so that the caller owns the refusal's type and
 * its wording. Each method is handed what a read was given, the sequence and the range, then the format that refused,
 * from which a caller reads its encoding and options back, then why it refused, and answers the exception to throw,
 * which must not be null. It is called only where a read refuses, and never by a {@code tryRead} or by
 * {@link BytesFormat#isValid}. The sequence must not be retained past the call.
 *
 * <p>A read of a {@link CharSequence} hands its refusal the very sequence it was given, the same reference, with the
 * range, so that a caller may know its call by it. A read of octets hands a {@code CharSequence} view of the caller's
 * whole array, made only when the read is refused and copying nothing, whose every character is the octet of its
 * value, with the range in octets.
 *
 * <p>There are two methods: a text not of the encoding, and a text whose number of octets an option refuses. Every
 * option of a format but its encoding is a bound on that number. No method has a default: every format has a bound
 * on the number of octets, whatever its options, so a refusal that answered only {@link #syntax} would be called for
 * {@link #length} at a long text.
 */
public interface ReadRefusal {

    /**
     * The exception for the text over {@code [from, to)} of {@code text}, which is not of {@code format}'s encoding. Of
     * octets, {@code text} is a {@link CharSequence} whose every character is the octet of its value, made only for
     * this call.
     *
     * @param reason what was wrong, as {@link BytesSyntaxException#reason()} says it
     * @param index where, as {@link BytesSyntaxException#index()} says it: into {@code text}, counted from its start
     *        and not from {@code from}, or -1 for {@link Reason#LENGTH}
     */
    RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason, int index);

    /**
     * The exception for the text over {@code [from, to)} of {@code text}, whose size says it holds {@code count}
     * octets, which break {@code constraint}, the bound of {@code format} whose figure is {@code bound}: the first in
     * judging order they break. It is judged before the form, so the text may be none of the encoding.
     */
    RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint, long count,
            long bound);

    /**
     * The refusal a format reads with where it is given none: a {@link BytesSyntaxException} or a
     * {@link BytesConstraintException}, with what its method is handed and nothing of the text.
     */
    static ReadRefusal throwing() {
        return ThrowingRefusals.READ;
    }
}
