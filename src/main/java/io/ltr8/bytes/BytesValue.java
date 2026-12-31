package io.ltr8.bytes;

/**
 * Makes the value of the octets a read admits: given at the read ({@link BytesFormat#readValue}), so that the caller
 * decides what that read answers while the format's options and refusals stay the same. A read calls it once for a
 * text it admits, after the octets are written and the options are judged, and never for a text it refuses.
 *
 * <p>It is handed the octets and not the text: the octets are the value of a text, whose spelling the caller already
 * holds. It is handed the array and the range, so that a function capturing nothing serves every call, and a format's
 * write of the same array and range, {@link BytesFormat#write(StringBuilder, byte[], int, int)}, writes them back.
 *
 * @param <T> the value the read returns
 */
@FunctionalInterface
public interface BytesValue<T> {

    /**
     * The value of the octets {@code octets} holds over {@code [from, to)}: a new array of the octets alone, from 0,
     * which is the caller's to keep. What it returns is the read's result. A value function may not answer null: every
     * read through one that does, {@code readValue} and {@code tryReadValue} alike, throws a
     * {@link NullPointerException}, so a read never answers null and an empty {@code tryReadValue} is always a refusal.
     */
    T of(byte[] octets, int from, int to);
}
