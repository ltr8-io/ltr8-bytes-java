package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.Rfc4648.Octets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.stream.Stream;

/**
 * Reads octets as its {@link BytesEncoding} does and judges how many there are against the options: from
 * {@link BytesEncoding#parser()}. Immutable, and safe to share between threads.
 *
 * <p>The options count octets, never characters: four characters are three octets in base64 and two in base16. <b>A text
 * of more than 16 MiB of octets is refused</b>, 16,777,216, unless {@link Builder#maxLength} sets another limit, of 128 MiB
 * at most, or {@link Builder#length} an exact number. The limit is this library's own and no standard's.
 *
 * <p>The number is counted from the text's code points and padding, and is judged before the text's form, in the order
 * {@link Constraint} declares, the bounds before the exact length. So a text an option refuses is refused for that,
 * whatever else is wrong with it, and before an octet is decoded.
 *
 * <p>The caller decides what a refusal is where it gives the array the octets are written into:
 * {@link #parse(CharSequence, int, int, byte[], int, BytesRefusal)} calls a {@link BytesRefusal} in place of
 * throwing. {@code tryParse}, {@code isValid} and {@link #violation} consult no caller's function: they state what
 * the options admit.
 *
 * <p>Text is read as {@link BytesEncoding} reads it, whole or as a range {@code [from, to)}, or as a range of octets
 * in a {@code byte[]}. It must not change during a call, and nothing retains it after the call returns.
 */
public final class BytesParser {

    /** The parser of every base64 text of up to 16 MiB of octets: no option set. */
    public static final BytesParser BASE64 = BytesEncoding.BASE64.parser().build();

    /** The parser of every base64url text of up to 16 MiB of octets: no option set. */
    public static final BytesParser BASE64URL = BytesEncoding.BASE64URL.parser().build();

    /** The parser of every base32 text of up to 16 MiB of octets: no option set. */
    public static final BytesParser BASE32 = BytesEncoding.BASE32.parser().build();

    /** The parser of every base16 text of up to 16 MiB of octets: no option set. */
    public static final BytesParser BASE16 = BytesEncoding.BASE16.parser().build();

    /** The answer of {@code tryParse} to every refusal, which no octets' end is, so that none allocates. */
    private static final BytesRefusal NONE = (text, from, to, encoding, reason, index) -> -1;

    /** The array a refused count is read into, which a read never reaches: the count is refused first. */
    private static final byte[] NOWHERE = new byte[0];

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

    private BytesParser(Builder builder) {
        this.encoding = builder.encoding;
        this.length = builder.length == null ? -1 : builder.length;
        this.minLength = builder.minLength == null ? -1 : builder.minLength;
        Long most = builder.most();
        this.maxLength = most == null ? -1 : most;
    }

    /**
     * The octets {@code text} spells, if the options admit their number.
     *
     * @return the octets
     * @throws BytesSyntaxException if the text is not of the encoding
     * @throws BytesConstraintException if an option refuses the number of octets counted from its size
     * @throws NullPointerException if {@code text} is null
     */
    public byte[] parse(CharSequence text) {
        return parse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /**
     * The octets {@code text} spells over {@code [from, to)}, if the options admit their number.
     *
     * @return the octets
     * @throws BytesSyntaxException if the text is not of the encoding
     * @throws BytesConstraintException if an option refuses the number of octets counted from its size
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public byte[] parse(CharSequence text, int from, int to) {
        int count = admitted(Rfc4648.count(encoding, text, from, to));
        if (count >= 0 && JdkBase64.decodes(encoding, text, from, to)) {
            try {
                return JdkBase64.decode(encoding, text, from, to);
            } catch (IllegalArgumentException refused) {
                refused(text, from, to, BytesRefusal.throwing(), refused);
            }
        }
        byte[] octets = count < 0 ? NOWHERE : new byte[count];
        read(text, from, to, octets, 0, BytesRefusal.throwing());
        return octets;
    }

    /**
     * Writes the octets {@code text} spells over {@code [from, to)} into {@code destination} from {@code offset}, if
     * the options admit their number, and otherwise answers what {@code refusal} does:
     * {@link #parse(CharSequence, int, int)} with the caller deciding what a refusal is. {@link BytesEncoding#count}
     * says how many octets a text holds, so that the array can be sized first.
     *
     * <p>The options are judged first, then the text's length, then the room in {@code destination}, and only then is an
     * octet written; a refusal found after that may leave some of the octets written. A text beyond ASCII, which is
     * none of the encoding, may be refused by an option only then.
     *
     * @return the index after the last octet written, {@code offset} and the count; or what {@code refusal} returns
     * @throws IndexOutOfBoundsException if the range is not within {@code text}, or {@code destination} has room for
     *         fewer octets than the text holds from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public int parse(CharSequence text, int from, int to, byte[] destination, int offset, BytesRefusal refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, destination, offset, refusal);
    }

    /** The octets {@code text} spells, or empty where it is not of the encoding or an option refuses them. */
    public Optional<byte[]> tryParse(CharSequence text) {
        return tryParse(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** The octets {@code text} spells over {@code [from, to)}, or empty where it is not of the encoding or is refused. */
    public Optional<byte[]> tryParse(CharSequence text, int from, int to) {
        int count = admitted(Rfc4648.count(encoding, text, from, to));
        if (count < 0) {
            return Optional.empty();
        }
        if (JdkBase64.decodes(encoding, text, from, to)) {
            try {
                return Optional.of(JdkBase64.decode(encoding, text, from, to));
            } catch (IllegalArgumentException refused) {
                return Optional.empty();
            }
        }
        byte[] octets = new byte[count];
        return decode(text, from, to, count, octets, 0, NONE) < 0 ? Optional.empty() : Optional.of(octets);
    }

    /** Whether {@link #parse(CharSequence)} would return octets. */
    public boolean isValid(CharSequence text) {
        return isValid(text, 0, Objects.requireNonNull(text, "text").length());
    }

    /** Whether {@link #parse(CharSequence, int, int)} would return octets. */
    public boolean isValid(CharSequence text, int from, int to) {
        return admitted(Rfc4648.count(encoding, text, from, to)) >= 0
                && Rfc4648.scan(encoding, text, from, to, null, 0) == Rfc4648.ADMITTED;
    }

    /**
     * The octets the ASCII octets of {@code text} over {@code [from, to)} spell, if the options admit their number:
     * {@link #parse(CharSequence, int, int)} of the text they hold, read in place. A refusal's index counts octets
     * into {@code text}. The text's length is counted in characters, so the reason is the one the same text held as
     * characters is refused for, but where {@link java.util.Base64} judges one of the two.
     *
     * @throws BytesSyntaxException if the text is not of the encoding
     * @throws BytesConstraintException if an option refuses the number of octets counted from its size
     * @throws IndexOutOfBoundsException if the range is not within {@code text}
     * @throws NullPointerException if {@code text} is null
     */
    public byte[] parse(byte[] text, int from, int to) {
        int count = admitted(Rfc4648.count(encoding, text, from, to));
        if (count >= 0 && JdkBase64.decodes(encoding, from, to)) {
            try {
                return JdkBase64.decode(encoding, text, from, to);
            } catch (IllegalArgumentException refused) {
                refused(new Octets(text), from, to, BytesRefusal.throwing(), refused);
            }
        }
        byte[] octets = count < 0 ? NOWHERE : new byte[count];
        read(text, from, to, octets, 0, BytesRefusal.throwing());
        return octets;
    }

    /**
     * {@link #parse(CharSequence, int, int, byte[], int, BytesRefusal)} of the octets of {@code text} over
     * {@code [from, to)}, read as {@link #parse(byte[], int, int)} reads them. A refusal function is handed the octets
     * as a {@link CharSequence} whose every character is the octet of its value, made only for it.
     *
     * @throws IndexOutOfBoundsException if the range is not within {@code text}, or {@code destination} has room for
     *         fewer octets than the text holds from {@code offset}, before anything is written
     * @throws NullPointerException if an argument is null
     */
    public int parse(byte[] text, int from, int to, byte[] destination, int offset, BytesRefusal refusal) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(destination, "destination");
        Objects.requireNonNull(refusal, "refusal");
        return read(text, from, to, destination, offset, refusal);
    }

    /**
     * The octets the text held as octets over {@code [from, to)} spells, or empty where it is not of the encoding or
     * is refused.
     */
    public Optional<byte[]> tryParse(byte[] text, int from, int to) {
        int count = admitted(Rfc4648.count(encoding, text, from, to));
        if (count < 0) {
            return Optional.empty();
        }
        if (JdkBase64.decodes(encoding, from, to)) {
            try {
                return Optional.of(JdkBase64.decode(encoding, text, from, to));
            } catch (IllegalArgumentException refused) {
                return Optional.empty();
            }
        }
        byte[] octets = new byte[count];
        return decode(text, from, to, count, octets, 0, NONE) < 0 ? Optional.empty() : Optional.of(octets);
    }

    /** Whether {@link #parse(byte[], int, int)} would return octets. */
    public boolean isValid(byte[] text, int from, int to) {
        return admitted(Rfc4648.count(encoding, text, from, to)) >= 0
                && Rfc4648.admits(encoding, text, from, to, null, 0);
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

    /** The read behind every form that writes octets: the options and the text's length, the room, then the decode. */
    private int read(CharSequence text, int from, int to, byte[] destination, int offset, BytesRefusal refusal) {
        int count = admitted(Rfc4648.count(encoding, text, from, to));
        return count < 0 ? refused(text, from, to, refusal)
                : decode(text, from, to, count, destination, offset, refusal);
    }

    private int decode(CharSequence text, int from, int to, int count, byte[] destination, int offset,
            BytesRefusal refusal) {
        Objects.checkFromIndexSize(offset, count, destination.length);
        if (JdkBase64.decodes(encoding, text, from, to)) {
            IllegalArgumentException refused = JdkBase64.decode(encoding, text, from, to, count, destination,
                    offset);
            return refused == null ? offset + count : refused(text, from, to, refusal, refused);
        }
        return Rfc4648.scan(encoding, text, from, to, destination, offset) == Rfc4648.ADMITTED ? offset + count
                : refused(text, from, to, refusal);
    }

    /** {@link #read(CharSequence, int, int, byte[], int, BytesRefusal)} of octets, each the character of its value. */
    private int read(byte[] text, int from, int to, byte[] destination, int offset, BytesRefusal refusal) {
        int count = admitted(Rfc4648.count(encoding, text, from, to));
        return count < 0 ? refused(new Octets(text), from, to, refusal)
                : decode(text, from, to, count, destination, offset, refusal);
    }

    private int decode(byte[] text, int from, int to, int count, byte[] destination, int offset,
            BytesRefusal refusal) {
        Objects.checkFromIndexSize(offset, count, destination.length);
        if (JdkBase64.decodes(encoding, from, to)) {
            IllegalArgumentException refused = JdkBase64.decode(encoding, text, from, to, count, destination,
                    offset);
            return refused == null ? offset + count : refused(new Octets(text), from, to, refusal, refused);
        }
        return Rfc4648.admits(encoding, text, from, to, destination, offset) ? offset + count
                : refusal == NONE ? -1 : refused(new Octets(text), from, to, refusal);
    }

    /**
     * What {@code refusal} answers of a text refused, scanned once more for its reason and index, so that one scanner
     * judges why, whatever found it refused. {@code tryParse}'s answers the same whatever the reason, and scans none.
     */
    private int refused(CharSequence text, int from, int to, BytesRefusal refusal) {
        if (refusal == NONE) {
            return -1;
        }
        int count = counted(text, from, to);
        Constraint broken = count < 0 ? null : judge(count);
        return broken != null ? refusal.constraint(text, from, to, broken, count, limit(broken))
                : report(text, from, to, refusal, Rfc4648.refusal(encoding, text, from, to));
    }

    /** {@link #refused(CharSequence, int, int, BytesRefusal)} of a text the JDK's decoder refused, as {@code byTheJdk}. */
    private int refused(CharSequence text, int from, int to, BytesRefusal refusal, IllegalArgumentException byTheJdk) {
        int count = counted(text, from, to);
        Constraint broken = count < 0 ? null : judge(count);
        if (broken != null) {
            return refusal.constraint(text, from, to, broken, count, limit(broken));
        }
        long judged = Rfc4648.refusedByTheJdk(encoding, text, from, to);
        return Rfc4648.reason(judged) == BytesSyntaxException.Reason.DECODER
                ? refusal.decoder(text, from, to, encoding, byTheJdk) : report(text, from, to, refusal, judged);
    }

    private int report(CharSequence text, int from, int to, BytesRefusal refusal, long scanned) {
        if (scanned == Rfc4648.ADMITTED) {
            throw new IllegalStateException("a text the scanner admits was refused as " + encoding.label);
        }
        return refusal.syntax(text, from, to, encoding, Rfc4648.reason(scanned), Rfc4648.index(scanned));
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

    private long limit(Constraint constraint) {
        return switch (constraint) {
            case MIN_LENGTH -> minLength;
            case MAX_LENGTH -> maxLength;
            case LENGTH -> length;
        };
    }

    /**
     * The options of a {@link BytesParser}, each a number of octets of 134,217,728 at most, which is 128 MiB, and each unset
     * until given; an option given twice is the second.
     */
    public static final class Builder {

        private final BytesEncoding encoding;
        private Long length;
        private Long minLength;
        private Long maxLength;

        Builder(BytesEncoding encoding) {
            this.encoding = encoding;
        }

        /** The exact number of octets admitted. With it, {@link #maxLength} has no default. */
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
         * The parser of these options.
         *
         * @throws IllegalArgumentException naming the options, where one is negative or above 134,217,728,
         *         {@code minLength} is above {@code maxLength}, given or by default, or {@code length} is below
         *         {@code minLength} or above {@code maxLength}: options that admit no number of octets
         */
        public BytesParser build() {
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
            return new BytesParser(this);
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
