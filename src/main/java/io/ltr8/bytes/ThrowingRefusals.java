package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;

/**
 * {@link ReadRefusal#throwing()} and {@link WriteRefusal#throwing()}: where a format's exceptions are built, so that
 * their constructors stay out of the public surface.
 */
final class ThrowingRefusals {

    static final ReadRefusal READ = new ReadRefusal() {
        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason,
                int index) {
            return new BytesSyntaxException(encoding, reason, index, text, from, to);
        }

        @Override
        public RuntimeException constraint(CharSequence text, int from, int to, Constraint constraint, int count,
                long bound) {
            return new BytesConstraintException(constraint, count, bound);
        }
    };

    static final WriteRefusal WRITE = new WriteRefusal() {
        @Override
        public RuntimeException syntax(CharSequence text, BytesEncoding encoding, Reason reason, int index) {
            return new BytesSyntaxException(encoding, reason, index, text, 0, text.length());
        }

        @Override
        public RuntimeException constraint(CharSequence text, Constraint constraint, int count, long bound) {
            return new BytesConstraintException(constraint, count, bound);
        }

        @Override
        public RuntimeException constraint(byte[] octets, int from, int to, Constraint constraint, int count,
                long bound) {
            return new BytesConstraintException(constraint, count, bound);
        }
    };

    private ThrowingRefusals() {
    }
}
