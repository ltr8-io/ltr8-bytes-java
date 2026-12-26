package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;

/**
 * What a write of a {@link BytesFormat} throws in place of a value it refuses: the format is built with one
 * ({@link BytesFormat.Builder#writeRefusal}), and throws what it answers. A write refuses where the format's read would
 * refuse the text it would write: octets whose number an option refuses, and a {@code String} the read refuses. Each
 * method answers the exception to throw, which must not be null; it is called only where a write refuses, and the
 * sink is then as it was. No method has a default.
 */
public interface WriteRefusal {

    /**
     * The exception for {@code text}, a {@code String} written, which the format's read refuses as not of
     * {@code encoding}, for {@code reason} at {@code index}, an index into {@code text}.
     */
    RuntimeException syntax(CharSequence text, BytesEncoding encoding, Reason reason, int index);

    /**
     * The exception for {@code count} octets, or a text written whose size says it holds them, which break
     * {@code constraint}, whose option is {@code bound}.
     */
    RuntimeException constraint(Constraint constraint, int count, long bound);

    /**
     * The refusal a format writes with where it is given none: a {@link BytesSyntaxException} or a
     * {@link BytesConstraintException}, holding nothing of the value.
     */
    static WriteRefusal throwing() {
        return ThrowingRefusals.WRITE;
    }
}
