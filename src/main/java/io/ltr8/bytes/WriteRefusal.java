package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;

/**
 * What a write of a {@link BytesFormat} throws in place of a value it refuses: the format is built with one
 * ({@link BytesFormat.Builder#writeRefusal}), and throws what it answers. A write refuses where the format's read would
 * refuse the text it would write: octets whose number an option refuses, and a {@code String} the read refuses. Each
 * method is handed what the write was asked to write, so that a caller's own exception can word a message of it, then
 * the format that refused, then why, and answers the exception to throw, which must not be null; it is called only
 * where a write refuses, and the sink is then as it was. No method has a default.
 *
 * <p>There are three methods, one for each refusal of each thing a write takes: a {@code String} refused for its form
 * or for its number of octets, and octets refused for their number. The library's own refusal,
 * {@link #throwing()}, holds nothing of what it is handed.
 */
public interface WriteRefusal {

    /**
     * The exception for {@code text}, a {@code String} written, which the format's read refuses as not of
     * {@code format}'s encoding, for {@code reason} at {@code index}, an index into {@code text} from its start.
     */
    RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason, int index);

    /**
     * The exception for {@code text}, a {@code String} written, whose size says it holds {@code count} octets, which
     * break {@code constraint}, the bound of {@code format} whose figure is {@code bound}.
     */
    RuntimeException length(CharSequence text, BytesFormat format, Constraint constraint, long count, long bound);

    /**
     * The exception for the octets {@code [from, to)} of {@code octets}, {@code count} of them, written to a
     * {@code StringBuilder} or into the caller's array, which break {@code constraint}, the bound of {@code format}
     * whose figure is {@code bound}. {@code octets} is the caller's own array, handed over with no copy: the function
     * must not keep it or change it.
     */
    RuntimeException length(byte[] octets, int from, int to, BytesFormat format, Constraint constraint, long count,
            long bound);

    /**
     * The refusal a format writes with where it is given none: a {@link BytesSyntaxException} or a
     * {@link BytesConstraintException}, holding nothing of the value.
     */
    static WriteRefusal throwing() {
        return ThrowingRefusals.WRITE;
    }
}
