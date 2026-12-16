package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;

/**
 * {@link BytesRefusal#throwing()}: where the library's exceptions are built, so that their constructors stay
 * out of the public surface and a caller wanting them builds a parser with this refusal.
 */
final class ThrowingRefusal implements BytesRefusal<Object> {

    static final ThrowingRefusal INSTANCE = new ThrowingRefusal();

    private ThrowingRefusal() {
    }

    @Override
    public Object syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
        throw new BytesSyntaxException(encoding, reason, index, text, from, to);
    }

    @Override
    public Object decoder(CharSequence text, int from, int to, BytesEncoding encoding) {
        throw new BytesSyntaxException(encoding, Reason.DECODER, -1, text, from, to);
    }

    @Override
    public Object constraint(CharSequence text, int from, int to, Constraint constraint, int count, long bound) {
        throw new BytesConstraintException(constraint, count, bound);
    }
}
