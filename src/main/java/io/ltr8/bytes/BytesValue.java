package io.ltr8.bytes;

/**
 * Makes the value of the octets a parse admits: given to a parser's builder ({@link BytesParser.Builder#reading}) in
 * place of {@link #octets()}, so that the caller decides what a parse answers. A parse calls it once for a text it
 * admits, after the octets are written and the options are judged, and never for a text it refuses.
 *
 * <p>It is handed the octets and not the text: the octets are the value of a text, whose spelling the caller already
 * holds. A function that captures nothing and returns an instance it holds makes a parse that allocates nothing beyond
 * the octets, and nothing into the caller's array, but where {@link java.util.Base64} decodes a base64 or base64url
 * text long enough to gain by it: it takes a copy of text held as characters, and may decode into an array of its own
 * and copy it across. The README's table of what a parse allocates gives each figure.
 *
 * @param <T> the value the parse returns
 */
@FunctionalInterface
public interface BytesValue<T> {

    /**
     * The value of the octets {@code octets} holds over {@code [from, to)}. A parse into the caller's array hands it
     * that array, the octets written from the offset given, so that {@code to} is the index after the last of them;
     * every other parse hands it a new array of the octets alone, from 0, which is the caller's to keep. What it
     * returns, null included, is the parse's result, and a {@code tryParse} answers a null empty.
     */
    T of(byte[] octets, int from, int to);

    /**
     * The value of a parser built without {@link BytesParser.Builder#reading}: the array the octets are in. That is a
     * new array of exactly the octets, but from a parse into the caller's array, which answers that array.
     */
    static BytesValue<byte[]> octets() {
        return (octets, from, to) -> octets;
    }
}
