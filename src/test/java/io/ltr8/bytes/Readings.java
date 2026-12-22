package io.ltr8.bytes;

/**
 * Parsers the tests build with a value function and a refusal of their own, over the options of a parser they hold.
 * {@link #END} answers a parse into the caller's array with the index after its octets, which the tests assert.
 */
final class Readings {

    /** The index after the octets, boxed: a test's assertion, never a measured call's. */
    static final BytesValue<Integer> END = (octets, from, to) -> to;

    private Readings() {
    }

    /** A parser of {@code parser}'s encoding and options, answering with {@code value} and {@code refusal}. */
    static <T> BytesParser<T> reading(BytesParser<?> parser, BytesValue<T> value, BytesRefusal<T> refusal) {
        BytesParser.Builder<byte[]> builder = parser.encoding().parser();
        parser.length().ifPresent(builder::length);
        parser.minLength().ifPresent(builder::minLength);
        parser.maxLength().ifPresent(builder::maxLength);
        builder.allowMissingPadding(parser.allowMissingPadding());
        return builder.reading(value, refusal).build();
    }

    /** {@code parser}, answering {@link #END} and throwing its refusals. */
    static BytesParser<Integer> ending(BytesParser<?> parser) {
        return reading(parser, END, BytesRefusal.throwing());
    }

    /** The parser of {@code encoding} with no option set, answering {@link #END} and throwing its refusals. */
    static BytesParser<Integer> ending(BytesEncoding encoding) {
        return encoding.parser().reading(END, BytesRefusal.throwing()).build();
    }

    /** {@code parser}, answering {@link #END} and answering every refusal with {@code refused}. */
    static BytesParser<Integer> ending(BytesParser<?> parser, int refused) {
        return reading(parser, END, BytesRefusal.of((text, from, to, encoding, reason, index) -> refused,
                (text, from, to, constraint, count, bound) -> refused));
    }
}
