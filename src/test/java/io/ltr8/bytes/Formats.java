package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The formats the tests read and write through: of each encoding with no option set, and the text of octets as a
 * {@code String}, written by a format whose bound is the greatest, so that a test can write the text of more octets
 * than a format of no option reads.
 */
final class Formats {

    private static final Map<BytesEncoding, BytesFormat> ANY = new EnumMap<>(BytesEncoding.class);
    private static final Map<BytesEncoding, BytesFormat> WRITER = new EnumMap<>(BytesEncoding.class);

    static {
        for (BytesEncoding encoding : BytesEncoding.values()) {
            ANY.put(encoding, BytesFormat.builder().encoding(encoding).build());
            WRITER.put(encoding, BytesFormat.builder().encoding(encoding).maxLength(134_217_728).build());
        }
    }

    private Formats() {
    }

    /** The format of {@code encoding} with no option set. */
    static BytesFormat of(BytesEncoding encoding) {
        return ANY.get(encoding);
    }

    /** A builder of {@code encoding}. */
    static BytesFormat.Builder builder(BytesEncoding encoding) {
        return BytesFormat.builder().encoding(encoding);
    }

    /** An array a write into is refused for want of room, after the options are judged. */
    private static final byte[] NO_ROOM = new byte[0];

    /**
     * What a write of the octets {@code [from, to)} by {@code format} is refused for, or empty where it would write
     * them, held to agree with {@link BytesFormat#isWritable}: the constraint a caller reads from the write's refusal.
     */
    static Optional<Constraint> refusedFor(BytesFormat format, byte[] octets, int from, int to) {
        Objects.checkFromToIndex(from, to, octets.length);
        Optional<Constraint> refused;
        try {
            format.write(NO_ROOM, 0, octets, from, to);
            refused = Optional.empty();
        } catch (BytesConstraintException e) {
            refused = Optional.of(e.constraint());
        } catch (IndexOutOfBoundsException e) {
            refused = Optional.empty();
        }
        if (refused.isEmpty() != format.isWritable(octets, from, to)) {
            throw new AssertionError("isWritable disagrees with the write, which is refused for " + refused);
        }
        return refused;
    }

    static Optional<Constraint> refusedFor(BytesFormat format, byte[] octets) {
        return refusedFor(format, octets, 0, octets.length);
    }

    static String text(BytesEncoding encoding, byte[] octets) {
        return text(encoding, octets, 0, octets.length);
    }

    static String text(BytesEncoding encoding, byte[] octets, int from, int to) {
        StringBuilder sink = new StringBuilder();
        WRITER.get(encoding).write(sink, octets, from, to);
        return sink.toString();
    }
}
