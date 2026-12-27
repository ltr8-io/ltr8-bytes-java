package io.ltr8.bytes;

/**
 * A format's refusal, of one of two kinds: a {@link BytesSyntaxException} where the text is not of its encoding, and
 * the caller changes the text, and a {@link BytesConstraintException} where a format's option refuses its number of
 * octets, and the caller may move the option. A write throws them as a read does, for octets or a {@code String} the
 * read would refuse. A caller catches this one type and switches over it with no
 * {@code default}, which the compiler checks covers both kinds, or catches the {@code IllegalArgumentException} it
 * extends.
 *
 * <p>A new kind, a new permitted subclass, is a change a caller sees: it breaks a switch that has no {@code default}.
 *
 * <p>Refusals are not meant to be serialized; no serialized form is kept between versions.
 */
public sealed abstract class BytesParserException extends IllegalArgumentException
        permits BytesSyntaxException, BytesConstraintException {

    BytesParserException(String message) {
        super(message);
    }
}
