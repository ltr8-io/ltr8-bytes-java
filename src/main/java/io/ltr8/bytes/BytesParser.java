package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.Rfc4648.Octets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.stream.Stream;

/**
 * Reads octets as its {@link BytesEncoding} does, judges how many there are against the options, and answers with the
 * value function and the refusal it was built with: from {@link BytesEncoding#parser()}. Immutable, and safe to share
 * between threads where those two functions are.
 *
 * <p>The options count octets, never characters: four characters are three octets in base64 and two in base16. <b>A text
 * of more than 16 MiB of octets is refused</b>, 16,777,216, unless {@link Builder#maxLength} sets another bound, of 128 MiB
 * at most, or {@link Builder#length} an exact number. The bound is this library's own and no standard's.
 *
 * <p>The number is counted from the text's code points and padding, and is judged before the text's form, in the order
 * {@link Constraint} declares, the bounds before the exact length. So a text an option refuses is refused for that,
 * whatever else is wrong with it, and before an octet is decoded.
 *
 * <p>One option changes the form a text is read in: {@link Builder#allowMissingPadding} admits base64 and base64url
 * whose last quantum is short of its padding. Unset, a parser reads RFC 4648's padded text alone, and a text the
 * option would admit is refused as it is by {@link BytesEncoding}, for the same reason at the same index.
 *
 * <p>A refusal's reason and index are the library's own scan of the text, wherever {@link java.util.Base64} or the
 * scan itself found it refused: a {@code parse} pays for that second read, and a {@code tryParse} and an
 * {@code isValid}, which answer neither, do not.
 *
 * <p>The caller decides what a parse answers, once, on the builder: {@link Builder#reading} takes the
 * {@link BytesValue} that makes the value of the octets and the {@link BytesRefusal} that answers a refusal, and a
 * parser built without it answers the octets ({@link BytesValue#octets()}) and refuses with
 * {@link BytesRefusal#throwing()}. {@code parse} answers through the two; {@code tryParse} makes its value with the
 * value function and answers a refusal itself; {@code isValid} and {@link #violation} consult neither: they state
 * what the options admit.
 *
 * <p>Text is read as {@link BytesEncoding} reads it, whole or as a range {@code [from, to)}, or as a range of octets
 * in a {@code byte[]}. It must not change during a call, and nothing retains it after the call returns. The octets are
 * written into a new array, or into the caller's from an offset, which is the caller's to give at each call.
 *
 * @param <T> the value a parse returns
 */
public final class BytesParser<T> {

    /** The parser of every base64 text of up to 16 MiB of octets: no option set, and the octets its value. */
    public static final BytesParser<byte[]> BASE64 = BytesEncoding.BASE64.parser().build();

    /** The parser of every base64url text of up to 16 MiB of octets: no option set, and the octets its value. */
    public static final BytesParser<byte[]> BASE64URL = BytesEncoding.BASE64URL.parser().build();

    /** The parser of every base32 text of up to 16 MiB of octets: no option set, and the octets its value. */
    public static final BytesParser<byte[]> BASE32 = BytesEncoding.BASE32.parser().build();

    /** The parser of every base16 text of up to 16 MiB of octets: no option set, and the octets its value. */
    public static final BytesParser<byte[]> BASE16 = BytesEncoding.BASE16.parser().build();

    /**
     * {@code tryParse}'s refusal, which answers every refusal alike, so that none is scanned for its reason or made a
     * view of octets for, the text {@link java.util.Base64} refused among them. It is told by its identity, and never
     * called.
     */
    private static final BytesRefusal<Optional<Object>> EMPTY = BytesRefusal.of(
            (text, from, to, encoding, reason, index) -> Optional.empty(),
            (text, from, to, constraint, count, bound) -> Optional.empty());

    /** What {@link #violation} answers, by the constraint's ordinal, so that it allocates nothing. */
    private static final List<Optional<Constraint>> VIOLATIONS = Stream.of(Constraint.values()).map(Optional::of)
            .toList();

    private static final int DEFAULT_MAX_LENGTH = 16 << 20;
    private static final int GREATEST_LENGTH = 8 * DEFAULT_MAX_LENGTH;

    private final BytesEncoding encoding;
    /** Each -1 where there is none, which no coherent option is. */
    private final long length;
    private final long minLength;
    private final long maxLength;
    private final boolean allowMissingPadding;
    private final BytesValue<T> value;
    private final BytesRefusal<T> refusal;
    /** {@code value} under {@code tryParse}, made once here so that a call captures nothing. */
    private final BytesValue<Optional<T>> present;

    private BytesParser(Builder<T> builder) {
        this.encoding = builder.encoding;
        this.length = builder.length == null ? -1 : builder.length;
        this.minLength = builder.minLength == null ? -1 : builder.minLength;
        Long most = builder.most();
        this.maxLength = most == null ? -1 : most;
        this.allowMissingPadding = builder.allowMissingPadding;
        BytesValue<T> value = builder.value;
        this.value = value;
        this.refusal = builder.refusal;
        this.present = (octets, from, to) -> Optional.ofNullable(value.of(octets, from, to));
    }

    /**
     * What the value function makes of the octets {@code text} spells, if the options admit their number, and
     * otherwise what the refusal answers. The options are judged before the value function is called, so it is never
     * handed the octets of a text refused, and whatever either function returns or throws is the parse's. With the
     * builder's defaults it is the octets, and a refusal throws.
     *
     * @throws BytesSyntaxException with the default refusal, if the text is not of the encoding
     * @throws BytesConstraintException with the default refusal, if an option refuses the number of octets counted
     *         from its size
     * @throws NullPointerException if {@code text} is null
     */
    public T parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * {@link #parse(CharSequence)} of the text {@code text} holds over {@code [from, to)}. A refusal's index is into
     * {@code text}, not into the range.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T parse(CharSequence text, int from, int to) {
        return read(text, from, to, value, refusal);
    }

    /**
     * {@link #parse(CharSequence, int, int)} that writes the octets into {@code destination} from {@code offset}, and
     * hands the value function that array and the range written. {@link BytesEncoding#count} says how many octets a
     * text holds, so that the array can be sized first.
     *
     * <p>The options are judged first, then the text's length, then the room in {@code destination}, and only then is an
     * octet written; a refusal found after that may leave some of the octets written. A text beyond ASCII, which is
     * none of the encoding, may be refused by an option only then.
     *
     * @return what the value function makes of the octets at {@code [offset, offset + count)}, or what the refusal
     *         answers: with the builder's defaults, {@code destination}
     * @throws IndexOutOfBoundsException if the range is not within {@code text}, or {@code destination} has room for
     *         fewer octets than the text holds from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public T parse(CharSequence text, int from, int to, byte[] destination, int offset) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(destination, "destination");
        int count = admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding));
        if (count < 0) {
            return refused(text, from, to, refusal);
        }
        Objects.checkFromIndexSize(offset, count, destination.length);
        if (JdkBase64.decodes(encoding, text, from, to, allowMissingPadding)) {
            return JdkBase64.decode(encoding, text, from, to, count, destination, offset)
                    ? value.of(destination, offset, offset + count)
                    : hostRefused(text, from, to, destination, offset, value, refusal);
        }
        return Rfc4648.scan(encoding, text, from, to, destination, offset, allowMissingPadding) == Rfc4648.ADMITTED
                ? value.of(destination, offset, offset + count) : refused(text, from, to, refusal);
    }

    /**
     * What the value function makes of the octets {@code text} spells, or empty where it is not of the encoding or an
     * option refuses their number. The parser's refusal is never called: a refusal is answered empty. A value function
     * that returns null is answered empty too.
     *
     * @throws NullPointerException if {@code text} is null
     */
    public Optional<T> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * {@link #tryParse(CharSequence)} of the text {@code text} holds over {@code [from, to)}.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     */
    public Optional<T> tryParse(CharSequence text, int from, int to) {
        return read(text, from, to, present, empty());
    }

    /**
     * Whether {@code text} is of the encoding and the options admit its number of octets; neither the value function
     * nor the refusal is called.
     */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** {@link #isValid(CharSequence)} of the text {@code text} holds over {@code [from, to)}. */
    public boolean isValid(CharSequence text, int from, int to) {
        return admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding)) >= 0
                && Rfc4648.scan(encoding, text, from, to, null, 0, allowMissingPadding) == Rfc4648.ADMITTED;
    }

    /**
     * {@link #parse(CharSequence, int, int)} of the text the ASCII octets of {@code text} hold over {@code [from, to)},
     * read in place. A refusal's index counts octets into {@code text}. The text's length is counted in characters, so
     * the reason is the one the same text held as characters is refused for, but where {@link java.util.Base64} judges
     * one of the two. The refusal is handed the octets as a {@link CharSequence} whose every character is the octet of
     * its value, made only for it.
     *
     * @throws BytesSyntaxException with the default refusal, if the text is not of the encoding
     * @throws BytesConstraintException with the default refusal, if an option refuses the number of octets counted
     *         from its size
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public T parse(byte[] text, int from, int to) {
        return read(text, from, to, value, refusal);
    }

    /**
     * {@link #parse(CharSequence, int, int, byte[], int)} of the octets of {@code text} over {@code [from, to)}, read
     * as {@link #parse(byte[], int, int)} reads them.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}, or {@code destination} has room for
     *         fewer octets than the text holds from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public T parse(byte[] text, int from, int to, byte[] destination, int offset) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(destination, "destination");
        int count = admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding));
        if (count < 0) {
            return refused(text, from, to, refusal);
        }
        Objects.checkFromIndexSize(offset, count, destination.length);
        if (JdkBase64.decodes(encoding, text, from, to, allowMissingPadding)) {
            return JdkBase64.decode(encoding, text, from, to, count, destination, offset)
                    ? value.of(destination, offset, offset + count)
                    : hostRefused(text, from, to, destination, offset, value, refusal);
        }
        return Rfc4648.admits(encoding, text, from, to, destination, offset)
                ? value.of(destination, offset, offset + count) : refused(text, from, to, refusal);
    }

    /** {@link #tryParse(CharSequence)} of the text the ASCII octets of {@code text} hold over {@code [from, to)}. */
    public Optional<T> tryParse(byte[] text, int from, int to) {
        return read(text, from, to, present, empty());
    }

    /** {@link #isValid(CharSequence)} of the text the ASCII octets of {@code text} hold over {@code [from, to)}. */
    public boolean isValid(byte[] text, int from, int to) {
        return admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding)) >= 0
                && Rfc4648.admits(encoding, text, from, to, null, 0);
    }

    /**
     * The number of octets the text over {@code [from, to)} holds if this parser admits its form, known from its length
     * and its padding alone, so that an array can be sized for {@link #parse(CharSequence, int, int, byte[], int)}
     * before the text is read; -1 where those already refuse it. It is {@link BytesEncoding#count} of the encoding,
     * but where {@link #allowMissingPadding()} is set: then a text whose last quantum is short of its padding is
     * counted as its padded quantum is, {@code TQ} and {@code TQ=} as {@code TQ==}. The options are not judged, and a
     * text counted may still be refused.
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

    /** The first option the number of {@code octets} breaks, or empty where every one admits it. */
    public Optional<Constraint> violation(byte[] octets) {
        Constraint broken = judge(Objects.requireNonNull(octets, "octets").length);
        return broken == null ? Optional.empty() : VIOLATIONS.get(broken.ordinal());
    }

    public BytesEncoding encoding() {
        return encoding;
    }

    public OptionalLong length() {
        return option(length);
    }

    public OptionalLong minLength() {
        return option(minLength);
    }

    /** The most octets admitted: 16,777,216 unless it is set, and empty where {@link #length()} is set and it is not. */
    public OptionalLong maxLength() {
        return option(maxLength);
    }

    /** Whether a base64 or base64url text's last quantum may be short of its padding: false unless it is set. */
    public boolean allowMissingPadding() {
        return allowMissingPadding;
    }

    private static OptionalLong option(long value) {
        return value < 0 ? OptionalLong.empty() : OptionalLong.of(value);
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
     * The one read behind every form that makes the array: a {@code tryParse} differs only in the pair it passes,
     * which builds no refusal. {@link java.util.Base64} decodes into an array of its own, which is the value's.
     */
    private <R> R read(CharSequence text, int from, int to, BytesValue<R> value, BytesRefusal<R> refusal) {
        int count = admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding));
        if (count < 0) {
            return refused(text, from, to, refusal);
        }
        if (JdkBase64.decodes(encoding, text, from, to, allowMissingPadding)) {
            byte[] octets;
            try {
                octets = JdkBase64.decode(encoding, text, from, to);
            } catch (IllegalArgumentException refused) {
                return hostRefused(text, from, to, null, 0, value, refusal);
            }
            return value.of(octets, 0, octets.length);
        }
        byte[] octets = new byte[count];
        return Rfc4648.scan(encoding, text, from, to, octets, 0, allowMissingPadding) == Rfc4648.ADMITTED
                ? value.of(octets, 0, count) : refused(text, from, to, refusal);
    }

    /** {@link #read(CharSequence, int, int, BytesValue, BytesRefusal)} of octets, each the character of its value. */
    private <R> R read(byte[] text, int from, int to, BytesValue<R> value, BytesRefusal<R> refusal) {
        int count = admitted(Rfc4648.count(encoding, text, from, to, allowMissingPadding));
        if (count < 0) {
            return refused(text, from, to, refusal);
        }
        if (JdkBase64.decodes(encoding, text, from, to, allowMissingPadding)) {
            byte[] octets;
            try {
                octets = JdkBase64.decode(encoding, text, from, to);
            } catch (IllegalArgumentException refused) {
                return hostRefused(text, from, to, null, 0, value, refusal);
            }
            return value.of(octets, 0, octets.length);
        }
        byte[] octets = new byte[count];
        return Rfc4648.admits(encoding, text, from, to, octets, 0) ? value.of(octets, 0, count)
                : refused(text, from, to, refusal);
    }

    @SuppressWarnings("unchecked")
    private static <R> BytesRefusal<Optional<R>> empty() {
        return (BytesRefusal<Optional<R>>) (BytesRefusal<?>) EMPTY;
    }

    /** {@code tryParse}'s answer to every refusal, given without a view of the octets made for it. */
    @SuppressWarnings("unchecked")
    private static <R> R answeredEmpty() {
        return (R) Optional.empty();
    }

    private <R> R refused(byte[] text, int from, int to, BytesRefusal<R> refusal) {
        return refusal == EMPTY ? answeredEmpty() : judged(new Octets(text), from, to, null, 0, null, refusal);
    }

    /**
     * What {@code refusal} answers of a text refused, scanned once more for its reason and index, so that one scanner
     * judges why, whatever found it refused: the scanner or the length. That second read is the slower path a reason
     * and an index cost, and only a caller who asks for them pays it: {@code tryParse}'s refusal answers the same
     * whatever the reason, and scans none, and {@code isValid} has no refusal. So {@link BytesRefusal#decoder} is
     * called by no read.
     */
    private <R> R refused(CharSequence text, int from, int to, BytesRefusal<R> refusal) {
        return judged(text, from, to, null, 0, null, refusal);
    }

    <R> R hostRefused(byte[] text, int from, int to, byte[] octets, int at, BytesValue<R> value,
            BytesRefusal<R> refusal) {
        return refusal == EMPTY ? answeredEmpty() : judged(new Octets(text), from, to, octets, at, value, refusal);
    }

    /**
     * {@link #refused(CharSequence, int, int, BytesRefusal)} of a text {@link java.util.Base64} refused, which names
     * no reason and no index. The library's scan is the authority on the grammar, so where it admits the text, which
     * no JDK is known to refuse, the text is decoded by that scan, into {@code octets} from {@code at}, or into a new
     * array where {@code octets} is null, and answered as a text the JDK read. {@code tryParse} takes the JDK's
     * refusal as it stands, since it reads no refused text again.
     */
    <R> R hostRefused(CharSequence text, int from, int to, byte[] octets, int at, BytesValue<R> value,
            BytesRefusal<R> refusal) {
        return judged(text, from, to, octets, at, value, refusal);
    }

    private <R> R judged(CharSequence text, int from, int to, byte[] octets, int at, BytesValue<R> value,
            BytesRefusal<R> refusal) {
        if (refusal == EMPTY) {
            return answeredEmpty();
        }
        int count = counted(text, from, to);
        Constraint broken = count < 0 ? null : judge(count);
        if (broken != null) {
            return refusal.constraint(text, from, to, broken, count, bound(broken));
        }
        long scanned = Rfc4648.refusal(encoding, text, from, to, allowMissingPadding);
        if (scanned != Rfc4648.ADMITTED) {
            return refusal.syntax(text, from, to, encoding, Rfc4648.reason(scanned), Rfc4648.index(scanned));
        }
        // Only the JDK can refuse a text this scan admits: the scanner and the length read it as this scan does.
        if (value == null) {
            throw new IllegalStateException("a text the scanner admits was refused as " + encoding.label);
        }
        int read = Rfc4648.count(encoding, text, from, to, allowMissingPadding);
        byte[] into = octets != null ? octets : new byte[read];
        Rfc4648.scan(encoding, text, from, to, into, at, allowMissingPadding);
        return value.of(into, at, at + read);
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
        if (maxLength >= 0 && count > maxLength) {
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
     * The options of a {@link BytesParser}, each unset until given; an option given twice is the second. Three are a
     * number of octets of 134,217,728 at most, which is 128 MiB, and one, {@link #allowMissingPadding}, admits base64
     * whose padding is left off, and is off unless it is set. Beside them, the value function and the refusal the parser
     * answers with, {@link BytesValue#octets()} and {@link BytesRefusal#throwing()} until {@link #reading} gives others.
     *
     * @param <T> the value a parse of the parser built returns
     */
    public static final class Builder<T> {

        private final BytesEncoding encoding;
        private final BytesValue<T> value;
        private final BytesRefusal<T> refusal;
        private Long length;
        private Long minLength;
        private Long maxLength;
        private boolean allowMissingPadding;

        Builder(BytesEncoding encoding, BytesValue<T> value, BytesRefusal<T> refusal) {
            this.encoding = encoding;
            this.value = value;
            this.refusal = refusal;
        }

        /**
         * A builder of these options whose parser makes a value with {@code value} and answers a refusal with
         * {@code refusal}. This builder is left as it was, so that no reference to it holds a parser of another value
         * than its type says.
         *
         * @throws NullPointerException if an argument is null
         */
        public <U> Builder<U> reading(BytesValue<U> value, BytesRefusal<U> refusal) {
            Builder<U> reading = new Builder<>(encoding, Objects.requireNonNull(value, "value"),
                    Objects.requireNonNull(refusal, "refusal"));
            reading.length = length;
            reading.minLength = minLength;
            reading.maxLength = maxLength;
            reading.allowMissingPadding = allowMissingPadding;
            return reading;
        }

        /** The exact number of octets admitted. With it, {@link #maxLength} has no default. */
        public Builder<T> length(long length) {
            this.length = length;
            return this;
        }

        /** The fewest octets admitted. One above 16,777,216 needs a {@link #maxLength} beside it. */
        public Builder<T> minLength(long minLength) {
            this.minLength = minLength;
            return this;
        }

        /** The most octets admitted: 16,777,216, which is 16 MiB, unless it or {@link #length} is given. */
        public Builder<T> maxLength(long maxLength) {
            this.maxLength = maxLength;
            return this;
        }

        /**
         * Whether the last quantum of a base64 or base64url text may be short of its padding, as RFC 9651's Byte
         * Sequence and RFC 7515's base64url write it: false, RFC 4648 §3.2's reading, unless it is set. Set, the
         * quantum's {@code =} may be left off, or one of its two: {@code TQ} and {@code TQ=} read as {@code TQ==}
         * does, and {@code TWE} as {@code TWE=}. A text of whole quanta is read as it is without the option, and
         * the text a parse is written back as is padded. Still refused: a last quantum of one character, for
         * {@link BytesSyntaxException.Reason#LENGTH} with no {@code =} and for
         * {@link BytesSyntaxException.Reason#PADDING} at its {@code =} with one; more {@code =} than complete the
         * quantum, for {@link BytesSyntaxException.Reason#TRAILING} at the first too many; and everything the
         * encoding refuses without the option, with the same reason and index. The options count the octets as
         * without it, from the text's code points less the {@code =} that end it, up to two.
         *
         * <p>Only a parser of {@link BytesEncoding#BASE64} or {@link BytesEncoding#BASE64URL} takes it:
         * {@link #build()} refuses it set for base32 or base16.
         */
        public Builder<T> allowMissingPadding(boolean allow) {
            this.allowMissingPadding = allow;
            return this;
        }

        /**
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where one is negative or above 134,217,728,
         *         {@code minLength} is above {@code maxLength}, given or by default, or {@code length} is below
         *         {@code minLength} or above {@code maxLength}: options that admit no number of octets; or where
         *         {@code allowMissingPadding} is set for an encoding other than base64 and base64url
         */
        public BytesParser<T> build() {
            if (allowMissingPadding && encoding != BytesEncoding.BASE64 && encoding != BytesEncoding.BASE64URL) {
                throw new IllegalArgumentException("allowMissingPadding is an option of base64 and base64url, and "
                        + encoding.label + " does not take it");
            }
            checkRange("minLength", minLength);
            checkRange("maxLength", maxLength);
            Long most = most();
            if (minLength != null && most != null && minLength > most) {
                throw new IllegalArgumentException("minLength " + minLength + " is above maxLength " + most
                        + ", so the parser would admit nothing");
            }
            checkRange("length", length);
            if (length != null && minLength != null && length < minLength) {
                throw new IllegalArgumentException("length " + length + " is below minLength " + minLength
                        + ", so the parser would admit nothing");
            }
            if (length != null && maxLength != null && length > maxLength) {
                throw new IllegalArgumentException("length " + length + " is above maxLength " + maxLength
                        + ", so the parser would admit nothing");
            }
            return new BytesParser<>(this);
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
