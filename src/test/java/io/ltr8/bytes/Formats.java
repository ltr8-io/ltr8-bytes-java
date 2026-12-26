package io.ltr8.bytes;

import java.util.EnumMap;
import java.util.Map;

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

    static String text(BytesEncoding encoding, byte[] octets) {
        return text(encoding, octets, 0, octets.length);
    }

    static String text(BytesEncoding encoding, byte[] octets, int from, int to) {
        StringBuilder sink = new StringBuilder();
        WRITER.get(encoding).write(sink, octets, from, to);
        return sink.toString();
    }
}
