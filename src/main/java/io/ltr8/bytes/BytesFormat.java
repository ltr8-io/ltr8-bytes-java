package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.bytes.Rfc4648.Octets;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * Reads octets from text in one {@link BytesEncoding} and writes them back, under one set of options: from
 * {@link #builder()}. Immutable, and as safe to share between threads as the refusals it is built with; safe where it
 * is given none.
 *
 * <p><b>The value is the octets.</b> A read answers them as a {@code byte[]} ({@link #readBytes}), as what the caller's
 * {@link BytesValue} makes of them ({@link #readValue}), or as the text it was given ({@link #readString}), and also
 * writes them into the caller's array ({@link #read(byte[], int, CharSequence, int, int)}). A write appends the text of
 * octets to a {@link StringBuilder}, or writes it into the caller's array as ASCII octets.
 *
 * <p>The options count octets, never characters: four characters are three octets in base64 and two in base16. <b>A text
 * of more than 16 MiB of octets is refused</b>, 16,777,216, unless {@link Builder#maxLength} sets another bound, of 128 MiB
 * at most, or {@link Builder#length} an exact number. The bound is this library's own and no standard's. The number is
 * counted from the text's code points and padding, and is judged before the text's form, in the order
 * {@link Constraint} declares. One option changes the form a text is read in: {@link Builder#allowMissingPadding}.
 *
 * <p>A read takes a whole text, a range {@code [from, to)} of one, or a range of the ASCII octets of a {@code byte[]}.
 * A refused read throws what the format's {@link ReadRefusal} answers, with the reason and the index of the library's
 * own scan of the text, wherever {@link java.util.Base64} or the scan found it refused. {@code tryRead} and its
 * siblings answer empty in place of refusing, and {@link #isValid} a boolean; neither calls the refusal, makes an
 * exception or reads a refused text twice.
 *
 * <p>A write writes the text that a read of this format gives back as the same octets: padded where the encoding has
 * padding, base32 in upper case, base16 in lower case, and the bits after the last octet zero. It refuses where that
 * read would refuse the text, so octets whose number an option refuses, the 16 MiB bound among them, through the
 * format's {@link WriteRefusal}, and the sink is then as it was. A write of a {@code String} appends it as given, where
 * {@link #readString} would read it.
 *
 * <p>Text must not change during a call, and nothing retains it after the call returns. Every array a read makes is
 * new, no array given is kept, and an array given to be written into is written from the offset given and no further
 * than the octets or the text written.
 */
public final class BytesFormat {

    /** The format of every base64 text of up to 16 MiB of octets: no option set, and the library's refusals. */
    public static final BytesFormat STANDARD = builder().build();

    /** The value of {@link #readBytes}: the new array of exactly the octets. */
    private static final BytesValue<byte[]> OCTETS = (octets, from, to) -> octets;

    /** What a quiet read answers for a refusal: no value function answers it. */
    private static final Object REFUSED = new Object();
    private static final int READ = 0;
    private static final int QUIET = 1;
    private static final int WRITE = 2;

    private static final int DEFAULT_MAX_LENGTH = 16 << 20;
    private static final int GREATEST_LENGTH = 8 * DEFAULT_MAX_LENGTH;

    private final BytesEncoding encoding;
    /** Each -1 where there is none, which no coherent option is. */
    private final long length;
    private final long minLength;
    /**
     * The most octets admitted: what the builder was given, else 16,777,216, or where an exact length is set, the
     * greatest any option admits, 134,217,728.
     */
    private final long maxLength;
    private final boolean allowMissingPadding;
    private final ReadRefusal readRefusal;
    private final WriteRefusal writeRefusal;

    private BytesFormat(Builder builder) {
        this.encoding = builder.encoding;
        this.length = builder.length == null ? -1 : builder.length;
        this.minLength = builder.minLength == null ? -1 : builder.minLength;
        Long most = builder.most();
        this.maxLength = most == null ? GREATEST_LENGTH : most;
        this.allowMissingPadding = builder.allowMissingPadding;
        this.readRefusal = builder.readRefusal;
        this.writeRefusal = builder.writeRefusal;
    }

    /** A builder of base64, no option set, and the library's refusals. */
    public static Builder builder() {
        return new Builder();
    }

    /** As {@link #readBytes(CharSequence, int, int)}, of the whole of {@code text}. */
    public byte[] readBytes(CharSequence text) {
        return readBytes(text, 0, length(text));
    }

    /**
     * The octets {@code [from, to)} of {@code text} spells in the format's encoding, if the options admit their number:
     * a new array of exactly the octets.
     *
     * @throws RuntimeException what the format's {@link ReadRefusal} answers, by default a
     *         {@link BytesSyntaxException} where the text is not of the encoding, or a {@link BytesConstraintException}
     *         where an option refuses the number of octets counted from its size
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public byte[] readBytes(CharSequence text, int from, int to) {
        return (byte[]) read(text, from, to, OCTETS, READ);
    }

    /**
     * As {@link #readBytes(CharSequence, int, int)}, of the ASCII octets {@code [from, to)} of {@code text}, read in
     * place. A refusal's index counts octets into {@code text}. The text's length is counted in characters, those UTF-8
     * decodes the octets to, so the reason is the one the same text held as characters is refused for. The refusal is
     * handed a {@link CharSequence} view of the whole of {@code text}, whose every character is the octet of its value,
     * with the range, made only for it.
     */
    public byte[] readBytes(byte[] text, int from, int to) {
        return (byte[]) read(text, from, to, OCTETS, READ);
    }

    /** As {@link #readValue(CharSequence, int, int, BytesValue)}, of the whole of {@code text}. */
    public <T> T readValue(CharSequence text, BytesValue<T> value) {
        return readValue(text, 0, length(text), value);
    }

    /**
     * What {@code value} makes of the octets {@code [from, to)} of {@code text} spells, if the options admit their
     * number. It is handed a new array of exactly the octets, from 0, which is the caller's to keep. The options and
     * the text are judged before {@code value} is called, so it is never handed the octets of a text refused; what it
     * returns or throws is the read's. A value function may not answer null: every read through one that does,
     * {@code readValue} and {@code tryReadValue} alike, throws a {@link NullPointerException}, so a read never answers
     * null and an empty {@code tryReadValue} is always a refusal.
     *
     * @throws RuntimeException what the format's {@link ReadRefusal} answers, where the text is refused
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} or {@code value} is null, or {@code value} answers null
     */
    @SuppressWarnings("unchecked")
    public <T> T readValue(CharSequence text, int from, int to, BytesValue<T> value) {
        return (T) read(text, from, to, Objects.requireNonNull(value, "value"), READ);
    }

    /** As {@link #readValue(CharSequence, int, int, BytesValue)}, of the octets {@code [from, to)} of {@code text}. */
    @SuppressWarnings("unchecked")
    public <T> T readValue(byte[] text, int from, int to, BytesValue<T> value) {
        return (T) read(text, from, to, Objects.requireNonNull(value, "value"), READ);
    }

    /** As {@link #readString(CharSequence, int, int)}, of the whole of {@code text}. */
    public String readString(CharSequence text) {
        return readString(text, 0, length(text));
    }

    /**
     * The text {@code [from, to)} of {@code text}, as given, if {@link #readBytes(CharSequence, int, int)} would read
     * it: judged by every option, and refused as that read refuses it. No octet is decoded into an array.
     *
     * @throws RuntimeException what the format's {@link ReadRefusal} answers, where the text is refused
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public String readString(CharSequence text, int from, int to) {
        if (!isValid(text, from, to)) {
            judged(text, from, to, null, 0, null, READ);
        }
        return string(text, from, to);
    }

    /** As {@link #readString(CharSequence, int, int)}, of the ASCII octets {@code [from, to)} of {@code text}. */
    public String readString(byte[] text, int from, int to) {
        if (!isValid(text, from, to)) {
            judged(new Octets(text), from, to, null, 0, null, READ);
        }
        return new String(text, from, to - from, StandardCharsets.ISO_8859_1);
    }

    /**
     * As {@link #read(byte[], int, CharSequence, int, int)}, of the whole of {@code text}.
     *
     * @throws NullPointerException if an argument is null
     */
    public int read(byte[] destination, int offset, CharSequence text) {
        return read(destination, offset, text, 0, length(text));
    }

    /**
     * Writes the octets {@code [from, to)} of {@code text} spells into {@code destination} from {@code offset}, if the
     * options admit their number, and answers the index after the last of them. {@link #count} says how many octets a
     * text holds, so that the array can be sized first.
     *
     * <p>The options are judged first, then the text's length, then the room in {@code destination}, and only then is an
     * octet written; a refusal found after that may leave some of the octets written. A text beyond ASCII, which is
     * none of the encoding, may be refused by an option only then.
     *
     * @return {@code offset} and the number of octets written
     * @throws RuntimeException what the format's {@link ReadRefusal} answers, where the text is refused
     * @throws IndexOutOfBoundsException if the range is not within {@code text}, or {@code destination} has room for
     *         fewer octets than the text holds from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public int read(byte[] destination, int offset, CharSequence text, int from, int to) {
        return into(destination, offset, text, from, to, READ);
    }

    /**
     * As {@link #read(byte[], int, CharSequence, int, int)}, of the ASCII octets {@code [from, to)} of {@code text},
     * read as {@link #readBytes(byte[], int, int)} reads them.
     */
    public int read(byte[] destination, int offset, byte[] text, int from, int to) {
        return into(destination, offset, text, from, to, READ);
    }

    /** As {@link #tryReadBytes(CharSequence, int, int)}, of the whole of {@code text}. */
    public Optional<byte[]> tryReadBytes(CharSequence text) {
        return tryReadBytes(text, 0, length(text));
    }

    /**
     * The octets {@link #readBytes(CharSequence, int, int)} would answer, or empty where it would refuse the text. The
     * refusal is not called.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public Optional<byte[]> tryReadBytes(CharSequence text, int from, int to) {
        return optional(read(text, from, to, OCTETS, QUIET));
    }

    /** As {@link #tryReadBytes(CharSequence, int, int)}, of the octets {@code [from, to)} of {@code text}. */
    public Optional<byte[]> tryReadBytes(byte[] text, int from, int to) {
        return optional(read(text, from, to, OCTETS, QUIET));
    }

    /** As {@link #tryReadValue(CharSequence, int, int, BytesValue)}, of the whole of {@code text}. */
    public <T> Optional<T> tryReadValue(CharSequence text, BytesValue<T> value) {
        return tryReadValue(text, 0, length(text), value);
    }

    /**
     * What {@link #readValue(CharSequence, int, int, BytesValue)} would answer, or empty where it would refuse the
     * text. The refusal is not called. A value function may not answer null: every read through one that does,
     * {@code readValue} and {@code tryReadValue} alike, throws a {@link NullPointerException}, so a read never answers
     * null and an empty {@code tryReadValue} is always a refusal.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} or {@code value} is null, or {@code value} answers null
     */
    public <T> Optional<T> tryReadValue(CharSequence text, int from, int to, BytesValue<T> value) {
        return optional(read(text, from, to, Objects.requireNonNull(value, "value"), QUIET));
    }

    /** As {@link #tryReadValue(CharSequence, int, int, BytesValue)}, of the octets {@code [from, to)} of {@code text}. */
    public <T> Optional<T> tryReadValue(byte[] text, int from, int to, BytesValue<T> value) {
        return optional(read(text, from, to, Objects.requireNonNull(value, "value"), QUIET));
    }

    /** As {@link #tryReadString(CharSequence, int, int)}, of the whole of {@code text}. */
    public Optional<String> tryReadString(CharSequence text) {
        return tryReadString(text, 0, length(text));
    }

    /**
     * What {@link #readString(CharSequence, int, int)} would answer, or empty where it would refuse the text. The
     * refusal is not called.
     */
    public Optional<String> tryReadString(CharSequence text, int from, int to) {
        return isValid(text, from, to) ? Optional.of(string(text, from, to)) : Optional.empty();
    }

    /** As {@link #tryReadString(CharSequence, int, int)}, of the octets {@code [from, to)} of {@code text}. */
    public Optional<String> tryReadString(byte[] text, int from, int to) {
        return isValid(text, from, to) ? Optional.of(new String(text, from, to - from, StandardCharsets.ISO_8859_1))
                : Optional.empty();
    }

    /** As {@link #tryRead(byte[], int, CharSequence, int, int)}, of the whole of {@code text}. */
    public OptionalInt tryRead(byte[] destination, int offset, CharSequence text) {
        return tryRead(destination, offset, text, 0, length(text));
    }

    /**
     * What {@link #read(byte[], int, CharSequence, int, int)} would answer, or empty where it would refuse the text,
     * which may leave some octets written. The refusal is not called; an array too short is still an
     * {@link IndexOutOfBoundsException}.
     */
    public OptionalInt tryRead(byte[] destination, int offset, CharSequence text, int from, int to) {
        int end = into(destination, offset, text, from, to, QUIET);
        return end < 0 ? OptionalInt.empty() : OptionalInt.of(end);
    }

    /** As {@link #tryRead(byte[], int, CharSequence, int, int)}, of the octets {@code [from, to)} of {@code text}. */
    public OptionalInt tryRead(byte[] destination, int offset, byte[] text, int from, int to) {
        int end = into(destination, offset, text, from, to, QUIET);
        return end < 0 ? OptionalInt.empty() : OptionalInt.of(end);
    }

    /** As {@link #isValid(CharSequence, int, int)}, of the whole of {@code text}. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, length(text));
    }

    /**
     * Whether a read of {@code [from, to)} of {@code text} would answer octets: no refusal is called, no exception made
     * and no array either.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public boolean isValid(CharSequence text, int from, int to) {
        return admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding)) >= 0
                && Rfc4648.scan(encoding, text, from, to, null, 0, allowMissingPadding) == Rfc4648.ADMITTED;
    }

    /** As {@link #isValid(CharSequence, int, int)}, of the octets {@code [from, to)} of {@code text}. */
    public boolean isValid(byte[] text, int from, int to) {
        return admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding)) >= 0
                && Rfc4648.admits(encoding, text, from, to, null, 0);
    }

    /**
     * The number of octets the text over {@code [from, to)} holds if this format admits its form, known from its length
     * and its padding alone, so that an array can be sized for {@link #read(byte[], int, CharSequence, int, int)} before
     * the text is read; -1 where those already refuse it. It is {@link BytesEncoding#count} of the encoding, but where
     * {@link #allowMissingPadding()} is set: then a text whose last quantum is short of its padding is counted as its
     * padded quantum is, {@code TQ} and {@code TQ=} as {@code TQ==}. The options are not judged, and a text counted may
     * still be refused.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public int count(CharSequence text, int from, int to) {
        return Rfc4648.count(encoding, text, from, to, allowMissingPadding);
    }

    /** {@link #count(CharSequence, int, int)} of the ASCII octets of {@code text} over {@code [from, to)}. */
    public int count(byte[] text, int from, int to) {
        return Rfc4648.count(encoding, text, from, to, allowMissingPadding);
    }

    /**
     * Whether {@link #write(StringBuilder, String)} would write {@code text}: true exactly where the format's read
     * admits it, as {@link #isValid(CharSequence)} answers. It calls neither refusal and allocates nothing.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public boolean isWritable(CharSequence text) {
        return isValid(Objects.requireNonNull(text, "text"));
    }

    /** As {@link #isWritable(byte[], int, int)}, of all of {@code octets}. */
    public boolean isWritable(byte[] octets) {
        return isWritable(octets, 0, Objects.requireNonNull(octets, "octets").length);
    }

    /**
     * Whether a write of the octets {@code [from, to)} of {@code octets} would write them: true exactly where every
     * option admits their number, and the write would not be refused. It calls neither refusal, makes no text and
     * allocates nothing. A caller who wants the constraint and its figures writes, and the refusal is handed them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code octets}
     * @throws NullPointerException if {@code octets} is null
     */
    public boolean isWritable(byte[] octets, int from, int to) {
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        return judge(to - from) == null;
    }

    /** As {@link #write(StringBuilder, byte[], int, int)}, of all of {@code octets}. */
    public void write(StringBuilder sink, byte[] octets) {
        write(sink, octets, 0, Objects.requireNonNull(octets, "octets").length);
    }

    /**
     * Appends to {@code sink} the text of the octets {@code [from, to)} of {@code octets}, the array and the range a
     * {@link BytesValue} is handed, which {@link #readBytes} reads back to the same octets: padded where the encoding
     * has padding, base32 in upper case, base16 in lower case, and the bits after the last octet zero.
     *
     * @throws RuntimeException what the format's {@link WriteRefusal} answers, by default a
     *         {@link BytesConstraintException}, where an option refuses the number of octets: its {@code length}, handed
     *         the format, the constraint, the count and the bound, and nothing of the octets; nothing is then appended
     * @throws IndexOutOfBoundsException if the range is not within {@code octets}
     * @throws NullPointerException if an argument is null
     * @throws OutOfMemoryError if the text would be longer than a {@code String} can be
     */
    public void write(StringBuilder sink, byte[] octets, int from, int to) {
        Objects.requireNonNull(sink, "sink");
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        judged(octets, from, to);
        sink.append(Rfc4648.text(encoding, octets, from, to));
    }

    /**
     * Appends {@code text} to {@code sink} as given, where {@link #readString} reads it.
     *
     * @throws RuntimeException what the format's {@link WriteRefusal} answers where the read would refuse it: its
     *         {@code syntax}, handed {@code text} with the reason and the index, or its {@code length}, handed the
     *         constraint and the figures and nothing of the text; nothing is then appended
     * @throws NullPointerException if an argument is null
     */
    public void write(StringBuilder sink, String text) {
        Objects.requireNonNull(sink, "sink");
        if (!isValid(Objects.requireNonNull(text, "text"), 0, text.length())) {
            judged(text, 0, text.length(), null, 0, null, WRITE);
        }
        sink.append(text);
    }

    /**
     * Writes the text of the octets {@code [from, to)} of {@code octets} into {@code destination} from {@code offset},
     * as ASCII octets: the text {@link #write(StringBuilder, byte[], int, int)} appends,
     * {@link BytesEncoding#textLength} of them.
     *
     * @return the index after the last octet written, {@code offset + encoding().textLength(to - from)}
     * @throws RuntimeException what the format's {@link WriteRefusal} answers where an option refuses the number of
     *         octets: its {@code length}, handed the format, the constraint, the count and the bound, and nothing of the
     *         octets; nothing is then written
     * @throws IndexOutOfBoundsException if the range is not within {@code octets}, or {@code destination} has room
     *         for less than the text from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public int write(byte[] destination, int offset, byte[] octets, int from, int to) {
        Objects.requireNonNull(destination, "destination");
        Objects.checkFromToIndex(from, to, Objects.requireNonNull(octets, "octets").length);
        judged(octets, from, to);
        long length = Rfc4648.textLength(encoding, to - from);
        if (offset < 0 || length > destination.length - (long) offset) {
            throw new IndexOutOfBoundsException("the " + encoding.label + " text of " + (to - from) + " octets is "
                    + length + " characters, and destination is " + destination.length + " long from offset "
                    + offset);
        }
        return Rfc4648.write(encoding, octets, from, to, destination, offset);
    }

    /** The encoding the format reads and writes: {@link BytesEncoding#BASE64} where the builder was given none. */
    public BytesEncoding encoding() {
        return encoding;
    }

    /**
     * The exact number of octets admitted, or empty where none was set, since then no exact number is required. It is an
     * option of its own beside {@link #minLength()} and {@link #maxLength()}, and is the figure a refusal of
     * {@code LENGTH} is handed. A caller who wants the tightest bounds reads it first.
     */
    public OptionalLong length() {
        return option(length);
    }

    /**
     * The fewest octets admitted by this option, the figure a refusal of {@code MIN_LENGTH} is handed: what the builder
     * was given, else 0, since no text holds fewer octets. An exact {@link #length()} does not change it, so a caller
     * who wants the tightest bounds reads {@link #length()} first.
     */
    public long minLength() {
        return Math.max(minLength, 0);
    }

    /**
     * The most octets admitted by this option, the figure a refusal of {@code MAX_LENGTH} is handed: what the builder
     * was given, else the default bound, 16,777,216. Where an exact {@link #length()} is set and this was not given,
     * there is no default, and it is 134,217,728, the most any option admits, {@link #maxLengthCeiling()}. An exact
     * length does not change it otherwise, so a caller who wants the tightest bounds reads {@link #length()} first.
     */
    public long maxLength() {
        return maxLength;
    }

    /**
     * The largest {@code maxLength} the builder takes: 134,217,728 octets, which is 128 MiB, eight times the default
     * bound, whatever the encoding. {@link Builder#build()} refuses an option above it. A {@code MAX_LENGTH} refusal
     * whose {@code bound()} is the format's {@code maxLengthCeiling()} cannot be moved by raising the option.
     */
    public long maxLengthCeiling() {
        return GREATEST_LENGTH;
    }

    /** Whether a base64 or base64url text's last quantum may be short of its padding: false unless it is set. */
    public boolean allowMissingPadding() {
        return allowMissingPadding;
    }

    private static OptionalLong option(long value) {
        return value < 0 ? OptionalLong.empty() : OptionalLong.of(value);
    }

    private static int length(CharSequence text) {
        return Objects.requireNonNull(text, "text").length();
    }

    /** The range as a {@code String}: a whole {@code String} is itself. */
    private static String string(CharSequence text, int from, int to) {
        if (text instanceof String string) {
            return string.substring(from, to);
        }
        return new StringBuilder(to - from).append(text, from, to).toString();
    }

    @SuppressWarnings("unchecked")
    private static <T> Optional<T> optional(Object answer) {
        return answer == REFUSED ? Optional.empty() : Optional.of((T) answer);
    }

    /**
     * What {@code value} makes of the octets {@code [from, to)} of {@code octets}, checked as soon as it answers: a null
     * taken for a value would be answered by {@code readValue} and taken for a refusal by {@code tryReadValue}.
     */
    private static Object made(BytesValue<?> value, byte[] octets, int from, int to) {
        return Objects.requireNonNull(value.of(octets, from, to), "the value function answered null");
    }

    /**
     * {@code count}, what {@link Rfc4648#count} answers, or -1 where an option refuses it. The count is the number the
     * options are judged on where the text is ASCII, as every text of an encoding is. So a text admitted is never
     * counted again, and one refused is judged by {@link Rfc4648#counted} before its form is.
     */
    private int admitted(int count) {
        return count >= 0 && judge(count) == null ? count : -1;
    }

    /**
     * The one read behind every form that makes an array: a quiet read differs only in its mode, under which a refusal
     * is answered {@link #REFUSED}, with no scan for its reason and no view of octets made for it. A text
     * {@link java.util.Base64} refused is taken as refused by a quiet read, which reads no refused text again.
     */
    private Object read(CharSequence text, int from, int to, BytesValue<?> value, int mode) {
        int count = admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding));
        if (count < 0) {
            return judged(text, from, to, null, 0, null, mode);
        }
        if (JdkBase64.decodes(encoding, text, from, to, allowMissingPadding)) {
            byte[] octets;
            try {
                octets = JdkBase64.decode(encoding, text, from, to);
            } catch (IllegalArgumentException refused) {
                return judged(text, from, to, null, 0, value, mode);
            }
            return made(value, octets, 0, octets.length);
        }
        byte[] octets = new byte[count];
        return Rfc4648.scan(encoding, text, from, to, octets, 0, allowMissingPadding) == Rfc4648.ADMITTED
                ? made(value, octets, 0, count) : judged(text, from, to, null, 0, null, mode);
    }

    /** {@link #read(CharSequence, int, int, BytesValue, int)} of octets, each the character of its value. */
    private Object read(byte[] text, int from, int to, BytesValue<?> value, int mode) {
        int count = admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding));
        if (count < 0) {
            return judged(text, from, to, null, 0, null, mode);
        }
        if (JdkBase64.decodes(encoding, text, from, to, allowMissingPadding)) {
            byte[] octets;
            try {
                octets = JdkBase64.decode(encoding, text, from, to);
            } catch (IllegalArgumentException refused) {
                return judged(text, from, to, null, 0, value, mode);
            }
            return made(value, octets, 0, octets.length);
        }
        byte[] octets = new byte[count];
        return Rfc4648.admits(encoding, text, from, to, octets, 0) ? made(value, octets, 0, count)
                : judged(text, from, to, null, 0, null, mode);
    }

    /**
     * The read into the caller's array: the index after the octets, or -1 where a quiet read refuses. The options are
     * judged, then the length, then the room, before an octet is written.
     */
    private int into(byte[] destination, int offset, CharSequence text, int from, int to, int mode) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(destination, "destination");
        int count = admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding));
        if (count < 0) {
            judged(text, from, to, null, 0, null, mode);
            return -1;
        }
        Objects.checkFromIndexSize(offset, count, destination.length);
        if (JdkBase64.decodes(encoding, text, from, to, allowMissingPadding)) {
            return JdkBase64.decode(encoding, text, from, to, count, destination, offset)
                    || judged(text, from, to, destination, offset, OCTETS, mode) != REFUSED ? offset + count : -1;
        }
        if (Rfc4648.scan(encoding, text, from, to, destination, offset, allowMissingPadding) == Rfc4648.ADMITTED) {
            return offset + count;
        }
        judged(text, from, to, null, 0, null, mode);
        return -1;
    }

    /** {@link #into(byte[], int, CharSequence, int, int, int)} of octets. */
    private int into(byte[] destination, int offset, byte[] text, int from, int to, int mode) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(destination, "destination");
        int count = admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding));
        if (count < 0) {
            judged(text, from, to, null, 0, null, mode);
            return -1;
        }
        Objects.checkFromIndexSize(offset, count, destination.length);
        if (JdkBase64.decodes(encoding, text, from, to, allowMissingPadding)) {
            return JdkBase64.decode(encoding, text, from, to, count, destination, offset)
                    || judged(text, from, to, destination, offset, OCTETS, mode) != REFUSED ? offset + count : -1;
        }
        if (Rfc4648.admits(encoding, text, from, to, destination, offset)) {
            return offset + count;
        }
        judged(text, from, to, null, 0, null, mode);
        return -1;
    }

    /** {@link #judged(CharSequence, int, int, byte[], int, BytesValue, int)} of octets, viewed only where not quiet. */
    private Object judged(byte[] text, int from, int to, byte[] octets, int at, BytesValue<?> value, int mode) {
        return mode == QUIET ? REFUSED : judged(new Octets(text), from, to, octets, at, value, mode);
    }

    /**
     * A text refused, judged once more for its constraint, its reason and its index, so that one scanner judges why,
     * whatever found it refused: the scanner, the length or {@link java.util.Base64}, which names no reason and no
     * index. A read throws what the read refusal answers, a write what the write refusal answers, and a quiet read
     * answers {@link #REFUSED} with no second read. The scan is the authority on the grammar, so where it admits a text
     * the JDK refused, which no JDK is known to do, the text is decoded by the scan, into {@code octets} from
     * {@code at}, or into a new array where {@code octets} is null, and answered by {@code value}.
     */
    private Object judged(CharSequence text, int from, int to, byte[] octets, int at, BytesValue<?> value, int mode) {
        if (mode == QUIET) {
            return REFUSED;
        }
        int count = counted(text, from, to);
        Constraint broken = count < 0 ? null : judge(count);
        if (broken != null) {
            if (mode == READ) {
                throw readRefusal.length(text, from, to, this, broken, count, bound(broken));
            }
            // The library's own refusal of a String's count is worded as a read's: the octets its code points hold,
            // where nothing would be written. A write of octets is worded by the octets it was to write.
            throw writeRefusal == ThrowingRefusals.WRITE ? new BytesConstraintException(broken, count, bound(broken))
                    : writeRefusal.length(this, broken, count, bound(broken));
        }
        long scanned = Rfc4648.refusal(encoding, text, from, to, allowMissingPadding);
        if (scanned != Rfc4648.ADMITTED) {
            Reason reason = Rfc4648.reason(scanned);
            int index = Rfc4648.index(scanned);
            throw mode == READ ? readRefusal.syntax(text, from, to, this, reason, index)
                    : writeRefusal.syntax(text, this, reason, index);
        }
        // Only the JDK can refuse a text this scan admits: the scanner and the length read it as this scan does.
        if (value == null) {
            throw new IllegalStateException("a text the scanner admits was refused as " + encoding.label);
        }
        int read = Rfc4648.count(encoding, text, from, to, allowMissingPadding);
        byte[] into = octets != null ? octets : new byte[read];
        Rfc4648.scan(encoding, text, from, to, into, at, allowMissingPadding);
        return made(value, into, at, at + read);
    }

    /**
     * What a read answers of a text {@link java.util.Base64} refused, as its catch of the JDK's exception calls
     * {@link #judged}: the seam by which a test hands it a text the scan admits, which no JDK refuses.
     */
    Object hostRefused(CharSequence text, int from, int to, byte[] octets, int at, BytesValue<?> value) {
        return judged(text, from, to, octets, at, value, READ);
    }

    /** {@link #hostRefused(CharSequence, int, int, byte[], int, BytesValue)} of octets. */
    Object hostRefused(byte[] text, int from, int to, byte[] octets, int at, BytesValue<?> value) {
        return judged(text, from, to, octets, at, value, READ);
    }

    /**
     * A write of the octets {@code [from, to)} of {@code octets}, judged by the options as a read of their text is, and
     * refused with the format, the constraint, the count and the bound, and nothing of the octets.
     */
    private void judged(byte[] octets, int from, int to) {
        int count = to - from;
        Constraint broken = judge(count);
        if (broken != null) {
            throw writeRefusal.length(this, broken, count, bound(broken));
        }
    }

    /**
     * The number of octets a refused text's code points count, or -1 where its length in its own units shows that no
     * option can break, which reads none of it. Any other text is counted once, which a refusal needs for its count
     * wherever an option breaks. One that no option breaks then holds no more code points than they admit: n of them
     * are read in at most 4n octets, or 2n UTF-16 units.
     */
    private int counted(CharSequence text, int from, int to) {
        long within = Rfc4648.countedWithin(encoding, text, from, to);
        return judge((int) (within >>> 32)) == null && judge((int) within) == null ? -1
                : Rfc4648.counted(encoding, text, from, to);
    }

    private Constraint judge(int count) {
        if (minLength >= 0 && count < minLength) {
            return Constraint.MIN_LENGTH;
        }
        if (count > maxLength) {
            return Constraint.MAX_LENGTH;
        }
        return length >= 0 && count != length ? Constraint.LENGTH : null;
    }

    private long bound(Constraint constraint) {
        return switch (constraint) {
            case MIN_LENGTH -> minLength;
            case MAX_LENGTH -> maxLength;
            case LENGTH -> length;
        };
    }

    /**
     * What a read of a {@link BytesFormat} throws in place of the octets of a text it refuses: the format is built with one
     * ({@link BytesFormat.Builder#readRefusal}), and throws what it answers, so that the caller owns the refusal's type and
     * its wording. Each method is handed what a read was given, the sequence and the range, then the format that refused,
     * from which a caller reads its encoding and options back, then why it refused, and answers the exception to throw,
     * which must not be null. It is called only where a read refuses, and never by a {@code tryRead} or by
     * {@link BytesFormat#isValid}. The sequence must not be retained past the call.
     *
     * <p>A read of a {@link CharSequence} hands its refusal the very sequence it was given, the same reference, with the
     * range, so that a caller may know its call by it. A read of octets hands a {@code CharSequence} view of the caller's
     * whole array, made only when the read is refused and copying nothing, whose every character is the octet of its
     * value, with the range in octets.
     *
     * <p>There are two methods: a text not of the encoding, and a text whose number of octets an option refuses. Every
     * option of a format but its encoding is a bound on that number. No method has a default: every format has a bound
     * on the number of octets, whatever its options, so a refusal that answered only {@link #syntax} would be called for
     * {@link #length} at a long text.
     */
    public interface ReadRefusal {

        /**
         * The exception for the text over {@code [from, to)} of {@code text}, which is not of {@code format}'s encoding. Of
         * octets, {@code text} is a {@link CharSequence} whose every character is the octet of its value, made only for
         * this call.
         *
         * @param reason what was wrong, as {@link BytesSyntaxException#reason()} says it
         * @param index where, as {@link BytesSyntaxException#index()} says it: into {@code text}, counted from its start
         *        and not from {@code from}, or -1 for {@link Reason#LENGTH}
         */
        RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason, int index);

        /**
         * The exception for the text over {@code [from, to)} of {@code text}, whose size says it holds {@code count}
         * octets, which break {@code constraint}, the bound of {@code format} whose figure is {@code bound}: the first in
         * judging order they break. It is judged before the form, so the text may be none of the encoding.
         */
        RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint, long count,
                long bound);

        /**
         * The refusal a format reads with where it is given none: a {@link BytesSyntaxException} or a
         * {@link BytesConstraintException}, with what its method is handed and nothing of the text.
         */
        static ReadRefusal throwing() {
            return ThrowingRefusals.READ;
        }
    }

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
         * is the octets its code points say it holds; the text is not handed. Nothing handed says which write was refused,
         * a write of octets or of a {@code String}.
         */
        RuntimeException length(BytesFormat format, Constraint constraint, long count, long bound);

        /**
         * The refusal a format writes with where it is given none: a {@link BytesSyntaxException} or a
         * {@link BytesConstraintException}, holding nothing of the value. A format whose write refusal is this one, given
         * or not, words a {@code String} refused for its count as a read does, "2 octets by the text's code points are
         * fewer than minLength 4", since the count is of its code points, and octets refused as "2 octets to write are
         * fewer than minLength 4". A caller's refusal that answers {@code throwing().length(...)} gets the wording of a
         * write of octets for both, since {@link #length} is not told which write called it.
         */
        static WriteRefusal throwing() {
            return ThrowingRefusals.WRITE;
        }
    }

    /**
     * The options of a {@link BytesFormat} and its refusals, each unset or the library's until given; an option given
     * twice is the second. The encoding is a reading, {@link BytesEncoding#BASE64} until given. Three options are a
     * number of octets of 134,217,728 at most, which is 128 MiB, and one, {@link #allowMissingPadding}, admits base64
     * whose padding is left off, and is off unless it is set.
     */
    public static final class Builder {

        private BytesEncoding encoding = BytesEncoding.BASE64;
        private Long length;
        private Long minLength;
        private Long maxLength;
        private boolean allowMissingPadding;
        private ReadRefusal readRefusal = ReadRefusal.throwing();
        private WriteRefusal writeRefusal = WriteRefusal.throwing();

        private Builder() {
        }

        /** The encoding the text is read and written in: {@link BytesEncoding#BASE64} until given. */
        public Builder encoding(BytesEncoding encoding) {
            this.encoding = Objects.requireNonNull(encoding, "encoding");
            return this;
        }

        /** The exact number of octets admitted. With it, {@link #maxLength} has no default, and is 128 MiB unless given. */
        public Builder length(long length) {
            this.length = length;
            return this;
        }

        /** The fewest octets admitted. One above 16,777,216 needs a {@link #maxLength} beside it. */
        public Builder minLength(long minLength) {
            this.minLength = minLength;
            return this;
        }

        /** The most octets admitted: 16,777,216, which is 16 MiB, unless it or {@link #length} is given. */
        public Builder maxLength(long maxLength) {
            this.maxLength = maxLength;
            return this;
        }

        /**
         * Whether the last quantum of a base64 or base64url text may be short of its padding, as RFC 9651's Byte
         * Sequence and RFC 7515's base64url write it: false, RFC 4648 §3.2's reading, unless it is set. Set, the
         * quantum's {@code =} may be left off, or one of its two: {@code TQ} and {@code TQ=} read as {@code TQ==}
         * does, and {@code TWE} as {@code TWE=}. A text of whole quanta is read as it is without the option, and a
         * write pads always. Still refused: a last quantum of one character, for
         * {@link BytesSyntaxException.Reason#LENGTH} with no {@code =} and for
         * {@link BytesSyntaxException.Reason#PADDING} at its {@code =} with one; more {@code =} than complete the
         * quantum, for {@link BytesSyntaxException.Reason#TRAILING} at the first too many; and everything the
         * encoding refuses without the option, with the same reason and index. The options count the octets as
         * without it, from the text's code points less the {@code =} that end it, up to two.
         *
         * <p>Only a format of {@link BytesEncoding#BASE64} or {@link BytesEncoding#BASE64URL} takes it:
         * {@link #build()} refuses it set for base32 or base16.
         */
        public Builder allowMissingPadding(boolean allow) {
            this.allowMissingPadding = allow;
            return this;
        }

        /** What a read throws in place of octets it refuses: {@link ReadRefusal#throwing()} until given. */
        public Builder readRefusal(ReadRefusal refusal) {
            readRefusal = Objects.requireNonNull(refusal, "refusal");
            return this;
        }

        /** What a write throws in place of a value it refuses: {@link WriteRefusal#throwing()} until given. */
        public Builder writeRefusal(WriteRefusal refusal) {
            writeRefusal = Objects.requireNonNull(refusal, "refusal");
            return this;
        }

        /**
         * The format of these options and refusals.
         *
         * @throws IllegalArgumentException naming the options, where one is negative or above 134,217,728,
         *         {@code minLength} is above {@code maxLength}, given or by default, or {@code length} is below
         *         {@code minLength} or above {@code maxLength}: options that admit no number of octets; or where
         *         {@code allowMissingPadding} is set for an encoding other than base64 and base64url
         */
        public BytesFormat build() {
            if (allowMissingPadding && encoding != BytesEncoding.BASE64 && encoding != BytesEncoding.BASE64URL) {
                throw new IllegalArgumentException("allowMissingPadding is an option of base64 and base64url, and "
                        + encoding.label + " does not take it");
            }
            checkRange("minLength", minLength);
            checkRange("maxLength", maxLength);
            Long most = most();
            if (minLength != null && most != null && minLength > most) {
                throw new IllegalArgumentException("minLength " + minLength + " is above maxLength " + most
                        + ", so the format would admit nothing");
            }
            checkRange("length", length);
            if (length != null && minLength != null && length < minLength) {
                throw new IllegalArgumentException("length " + length + " is below minLength " + minLength
                        + ", so the format would admit nothing");
            }
            if (length != null && maxLength != null && length > maxLength) {
                throw new IllegalArgumentException("length " + length + " is above maxLength " + maxLength
                        + ", so the format would admit nothing");
            }
            return new BytesFormat(this);
        }

        /** The most octets admitted: an exact number is a choice of one size, and has no default beside it. */
        private Long most() {
            return maxLength != null || length != null ? maxLength : Long.valueOf(DEFAULT_MAX_LENGTH);
        }

        private static void checkRange(String option, Long value) {
            if (value != null && value < 0) {
                throw new IllegalArgumentException(option + " is " + value + ", and no number of octets is negative");
            }
            if (value != null && value > GREATEST_LENGTH) {
                throw new IllegalArgumentException(option + " is " + value + ", and it is " + GREATEST_LENGTH
                        + " at most");
            }
        }
    }
}
