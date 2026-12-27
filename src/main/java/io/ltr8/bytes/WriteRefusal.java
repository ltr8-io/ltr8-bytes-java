package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;

/**
 * What a write of a {@link BytesFormat} throws in place of a value it refuses: the format is built with one
 * ({@link BytesFormat.Builder#writeRefusal}), and throws what it answers, which must not be null. A write refuses where
 * the format's read would refuse the text it would write: octets whose number an option refuses, and a {@code String}
 * the read refuses. It is called only where a write refuses, and the sink is then as it was. No method has a default.
 *
 * <p>There are two methods. {@link #syntax} is reached by a write of a {@code String} alone, and is handed the
 * caller's own text, by reference, so that a message can quote it. {@link #length} is reached by every write, of
 * octets, by parts, into an array and of a {@code String}, and is handed the format, the bound broken and the figures,
 * and nothing of what was written: octets and their text may be 128 MiB, and the caller has them at the call. A write
 * of octets is refused for nothing else, since every octet has a text; a destination without room is an
 * {@link IndexOutOfBoundsException}, which no refusal is called for. The library's own refusal, {@link #throwing()},
 * holds nothing of what it is handed.
 */
public interface WriteRefusal {

    /**
     * The exception for {@code text}, a {@code String} written, which the format's read refuses as not of
     * {@code format}'s encoding, for {@code reason} at {@code index}, an index into {@code text} from its start.
     * {@code text} is the caller's own, and no copy.
     */
    RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason, int index);

    /**
     * The exception for a write of {@code count} octets, which break {@code constraint}, the bound of {@code format}
     * whose figure is {@code bound}, as the accessor {@code constraint} names answers it. Of a {@code String}, the count
     * is the octets its size says it holds; the text is not handed.
     */
    RuntimeException length(BytesFormat format, Constraint constraint, long count, long bound);

    /**
     * The refusal a format writes with where it is given none: a {@link BytesSyntaxException} or a
     * {@link BytesConstraintException}, holding nothing of the value.
     */
    static WriteRefusal throwing() {
        return ThrowingRefusals.WRITE;
    }
}
