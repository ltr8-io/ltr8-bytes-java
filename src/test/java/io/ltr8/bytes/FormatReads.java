package io.ltr8.bytes;

import io.ltr8.bytes.HubAnswers.Answer;
import io.ltr8.bytes.HubAnswers.Answering;
import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;

/**
 * Every case of the hub's suite judged through the formats it is asked of: the {@link BytesFormat} of the case's
 * options with the library's refusals, the same with a caller's ({@link Answering}), and, for a base64 case of no
 * option, {@link BytesFormat#STANDARD}. Through each, every read of the text: {@code readBytes}, {@code readValue},
 * {@code readString} and the read into the caller's array, whole and over a range, of a {@code String}, a
 * {@code StringBuilder}, a {@code CharBuffer} and the octets of its UTF-8, or of the case's own octets; their
 * {@code tryRead} forms and {@code isValid}; and the write of the text itself. Through each, every write of the value:
 * an accepted case's value read, a {@code value}, and the value of a text refused for a length read again without the
 * lengths; to a sink, of a range of an array, into an array, and the check of each. An accepted case's {@code written}
 * is read back by each format it is asked of. Each answer is held whole to the case's by {@link HubAnswers#same}.
 */
final class FormatReads {

    static final String MISSING_PADDING = "allow_missing_padding";

    /**
     * The text before and after a range, so that a refusal's index is seen to count from the start of the caller's
     * buffer, and a read or a count of more than its range is seen: no character of either is of any alphabet or its
     * padding, so a read that takes any of it in is refused, at it or before it.
     */
    static final String BEFORE = "!#$";
    static final String AFTER = "%&*!";

    private static final BytesValue<byte[]> COPY = (octets, from, to) -> Arrays.copyOfRange(octets, from, to);

    private FormatReads() {
    }

    /** A format a case is asked of, named for the report. */
    record Asked(String name, BytesFormat format) {

        /** The entry points of the format, each telling its name under this one's as it is asked. */
        Entries.Points entries() {
            return Entries.of(name, format);
        }
    }

    /**
     * The format of {@code options}, of the case's encoding, with the library's refusals, or with {@code answering}'s,
     * which is told the format built.
     *
     * @throws IllegalArgumentException where the options build none
     */
    static BytesFormat format(String encoding, Map<String, Object> options, Answering answering) {
        BytesFormat.Builder builder = BytesFormat.builder()
                .encoding(BytesEncoding.valueOf(encoding.toUpperCase(Locale.ROOT)));
        Object length = options == null ? null : options.get("length");
        Object minLength = options == null ? null : options.get("min_length");
        Object maxLength = options == null ? null : options.get("max_length");
        Object missing = options == null ? null : options.get(MISSING_PADDING);
        if (length != null) {
            builder.length(HubSuite.longValue(length));
        }
        if (minLength != null) {
            builder.minLength(HubSuite.longValue(minLength));
        }
        if (maxLength != null) {
            builder.maxLength(HubSuite.longValue(maxLength));
        }
        if (missing != null) {
            builder.allowMissingPadding((Boolean) missing);
        }
        if (answering != null) {
            builder.readRefusal(answering).writeRefusal(answering);
        }
        BytesFormat format = builder.build();
        if (answering != null) {
            answering.built(format);
        }
        return format;
    }

    static List<String> judge(Case c) {
        List<String> differences = new ArrayList<>();
        List<Asked> formats = new ArrayList<>();
        try {
            formats.add(new Asked("format", format(c.format(), c.options(), null)));
            formats.add(new Asked("answering", format(c.format(), c.options(), new Answering())));
        } catch (IllegalArgumentException e) {
            if (c.refused() == null || !c.refused().options()) {
                differences.add("building the format was refused: " + e.getMessage());
            }
            return differences;
        }
        if (c.refused() != null && c.refused().options()) {
            differences.add("the format was built, and the case refuses its options");
            return differences;
        }
        if (c.options() == null && c.format().equals("base64")) {
            formats.add(new Asked("STANDARD", BytesFormat.STANDARD));
        }
        if (c.value() != null) {
            byte[] value = HexFormat.of().parseHex((String) c.value());
            for (Asked asked : formats) {
                writes(asked, value, HubAnswers.write(c), differences);
            }
            return differences;
        }
        for (Asked asked : formats) {
            if (c.octets() != null) {
                octets(asked, c, c.octets(), index -> index, differences);
            } else {
                text(asked, c, differences);
            }
        }
        if (c.accepted() != null) {
            byte[] read = HexFormat.of().parseHex((String) c.accepted());
            for (Asked asked : formats) {
                writes(asked, read, Answer.value(c.written()), differences);
                readBack(asked, c, differences);
            }
        } else if (c.refused().constraint() != null) {
            again(c, formats, differences);
        }
        return differences;
    }

    /** Every read of the case's text by {@code asked}, and the write of the text itself. */
    private static void text(Asked asked, Case c, List<String> differences) {
        Entries.Points f = asked.entries();
        String p = asked.name() + ".";
        String text = c.input();
        String buffer = BEFORE + text + AFTER;
        int from = BEFORE.length();
        int to = from + text.length();
        IntUnaryOperator whole = index -> Case.codePoints(text, index);
        IntUnaryOperator ranged = index -> Case.codePoints(text, index - from);
        Answer expected = HubAnswers.read(c);
        Answer string = expected.as(text);
        int room = text.length() + 2;
        HubAnswers.same(p + "readBytes(String)", expected, HubAnswers.answer(() -> hex(f.readBytes(text)), whole),
                differences);
        HubAnswers.same(p + "readBytes(CharBuffer)", expected,
                HubAnswers.answer(() -> hex(f.readBytes(CharBuffer.wrap(text))), whole), differences);
        HubAnswers.same(p + "readBytes(String, from, to)", expected,
                HubAnswers.answer(() -> hex(f.readBytes(buffer, from, to)), ranged), differences);
        HubAnswers.same(p + "readBytes(StringBuilder, from, to)", expected,
                HubAnswers.answer(() -> hex(f.readBytes(new StringBuilder(buffer), from, to)), ranged), differences);
        HubAnswers.same(p + "readBytes(CharBuffer, from, to)", expected,
                HubAnswers.answer(() -> hex(f.readBytes(CharBuffer.wrap(buffer), from, to)), ranged), differences);
        HubAnswers.same(p + "readValue(String)", expected, HubAnswers.answer(() -> hex(f.readValue(text, COPY)), whole),
                differences);
        HubAnswers.same(p + "readValue(StringBuilder, from, to)", expected,
                HubAnswers.answer(() -> hex(f.readValue(new StringBuilder(buffer), from, to, COPY)), ranged),
                differences);
        HubAnswers.same(p + "readString(String)", string, HubAnswers.answer(() -> f.readString(text), whole),
                differences);
        HubAnswers.same(p + "readString(StringBuilder, from, to)", string,
                HubAnswers.answer(() -> f.readString(new StringBuilder(buffer), from, to), ranged), differences);
        HubAnswers.same(p + "read(destination, offset, String, from, to)", expected,
                HubAnswers.answer(() -> into(room, d -> f.read(d, 1, buffer, from, to)), ranged), differences);
        HubAnswers.same(p + "read(destination, offset, StringBuilder)", expected,
                HubAnswers.answer(() -> into(room, d -> f.read(d, 1, new StringBuilder(text))), whole), differences);
        Answer quiet = expected.quiet();
        HubAnswers.same(p + "tryReadBytes(String)", quiet, HubAnswers.quietly(() -> f.tryReadBytes(text)
                .map(FormatReads::hex)), differences);
        HubAnswers.same(p + "tryReadBytes(String, from, to)", quiet,
                HubAnswers.quietly(() -> f.tryReadBytes(buffer, from, to).map(FormatReads::hex)), differences);
        HubAnswers.same(p + "tryReadValue(String)", quiet,
                HubAnswers.quietly(() -> f.tryReadValue(text, COPY).map(FormatReads::hex)), differences);
        HubAnswers.same(p + "tryReadValue(String, from, to)", quiet,
                HubAnswers.quietly(() -> f.tryReadValue(buffer, from, to, COPY).map(FormatReads::hex)), differences);
        HubAnswers.same(p + "tryReadString(String)", string.quiet(), HubAnswers.quietly(() -> f.tryReadString(text)),
                differences);
        HubAnswers.same(p + "tryReadString(String, from, to)", string.quiet(),
                HubAnswers.quietly(() -> f.tryReadString(buffer, from, to)), differences);
        HubAnswers.same(p + "tryRead(destination, offset, String)", quiet,
                HubAnswers.quietly(() -> tryInto(room, d -> f.tryRead(d, 1, text))), differences);
        HubAnswers.same(p + "tryRead(destination, offset, String, from, to)", quiet,
                HubAnswers.quietly(() -> tryInto(room, d -> f.tryRead(d, 1, buffer, from, to))), differences);
        HubAnswers.check(p + "isValid(String)", expected, () -> f.isValid(text), differences);
        HubAnswers.check(p + "isValid(String, from, to)", expected, () -> f.isValid(buffer, from, to), differences);
        HubAnswers.write(p + "write(StringBuilder, String)", string, sink -> f.write(sink, text), whole, differences);
        HubAnswers.check(p + "isWritable(CharSequence)", expected, () -> f.isWritable(text), differences);
        if (expected.isValue()) {
            HubAnswers.same(p + "count(String, from, to)", HubAnswers.counted(expected),
                    HubAnswers.answer(() -> String.valueOf(f.count(buffer, from, to)), ranged), differences);
        }
        // A text of a lone surrogate has no octets: getBytes answers those of another text.
        if (StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            byte[] octets = text.getBytes(StandardCharsets.UTF_8);
            octets(asked, c, octets, index -> {
                if (index < octets.length && (octets[index] & 0xC0) == 0x80) {
                    throw new IllegalArgumentException("the index " + index + " is inside a character");
                }
                return (int) new String(octets, 0, index, StandardCharsets.UTF_8).codePoints().count();
            }, differences);
        }
    }

    /**
     * Every read of the octets {@code text} by {@code asked}, as an array of its own and as a range of a larger one,
     * {@code units} taking an index into them to the case's.
     */
    private static void octets(Asked asked, Case c, byte[] text, IntUnaryOperator units, List<String> differences) {
        byte[] before = BEFORE.getBytes(StandardCharsets.US_ASCII);
        byte[] after = AFTER.getBytes(StandardCharsets.US_ASCII);
        byte[] buffer = Arrays.copyOf(before, before.length + text.length + after.length);
        System.arraycopy(text, 0, buffer, before.length, text.length);
        System.arraycopy(after, 0, buffer, before.length + text.length, after.length);
        octets(asked, c, text, 0, text.length, "byte[]", units, differences);
        octets(asked, c, buffer, before.length, before.length + text.length, "a range of byte[]",
                index -> units.applyAsInt(index - before.length), differences);
    }

    private static void octets(Asked asked, Case c, byte[] buffer, int from, int to, String of, IntUnaryOperator units,
            List<String> differences) {
        Entries.Points f = asked.entries();
        String p = asked.name() + ".";
        Answer expected = HubAnswers.read(c);
        Answer string = expected.as(new String(buffer, from, to - from, StandardCharsets.ISO_8859_1));
        int room = to - from + 2;
        HubAnswers.same(p + "readBytes(" + of + ")", expected,
                HubAnswers.answer(() -> hex(f.readBytes(buffer, from, to)), units), differences);
        HubAnswers.same(p + "readValue(" + of + ")", expected,
                HubAnswers.answer(() -> hex(f.readValue(buffer, from, to, COPY)), units), differences);
        HubAnswers.same(p + "readString(" + of + ")", string,
                HubAnswers.answer(() -> f.readString(buffer, from, to), units), differences);
        HubAnswers.same(p + "read(destination, offset, " + of + ")", expected,
                HubAnswers.answer(() -> into(room, d -> f.read(d, 1, buffer, from, to)), units), differences);
        Answer quiet = expected.quiet();
        HubAnswers.same(p + "tryReadBytes(" + of + ")", quiet,
                HubAnswers.quietly(() -> f.tryReadBytes(buffer, from, to).map(FormatReads::hex)), differences);
        HubAnswers.same(p + "tryReadValue(" + of + ")", quiet,
                HubAnswers.quietly(() -> f.tryReadValue(buffer, from, to, COPY).map(FormatReads::hex)), differences);
        HubAnswers.same(p + "tryReadString(" + of + ")", string.quiet(),
                HubAnswers.quietly(() -> f.tryReadString(buffer, from, to)), differences);
        HubAnswers.same(p + "tryRead(destination, offset, " + of + ")", quiet,
                HubAnswers.quietly(() -> tryInto(room, d -> f.tryRead(d, 1, buffer, from, to))), differences);
        HubAnswers.check(p + "isValid(" + of + ")", expected, () -> f.isValid(buffer, from, to), differences);
        if (expected.isValue()) {
            HubAnswers.same(p + "count(" + of + ")", HubAnswers.counted(expected),
                    HubAnswers.answer(() -> String.valueOf(f.count(buffer, from, to)), units), differences);
        }
    }

    /**
     * Every write of {@code octets} by {@code asked}, held to {@code expected}: to a sink, of a range of a larger array,
     * into an array, and the check of the whole and of the range.
     */
    static void writes(Asked asked, byte[] octets, Answer expected, List<String> differences) {
        Entries.Points f = asked.entries();
        String p = asked.name() + ".";
        byte[] padded = new byte[octets.length + 4];
        System.arraycopy(octets, 0, padded, 2, octets.length);
        int end = 2 + octets.length;
        HubAnswers.write(p + "write(StringBuilder, byte[])", expected, sink -> f.write(sink, octets), index -> index,
                differences);
        HubAnswers.write(p + "write(StringBuilder, byte[], from, to)", expected, sink -> f.write(sink, padded, 2, end),
                index -> index, differences);
        HubAnswers.into(p + "write(destination, offset, byte[], from, to)", expected,
                (int) f.format().encoding().textLength(octets.length), d -> f.write(d, HubAnswers.AT, padded, 2, end),
                differences);
        HubAnswers.check(p + "isWritable(byte[])", expected, () -> f.isWritable(octets), differences);
        HubAnswers.check(p + "isWritable(byte[], from, to)", expected, () -> f.isWritable(padded, 2, end),
                differences);
    }

    /**
     * The contract's read back of an accepted case's {@code written}: the format that wrote it reads it as the value the
     * case's read gave. A text the suite holds as no case's input is read here alone.
     */
    private static void readBack(Asked asked, Case c, List<String> differences) {
        Entries.Points f = asked.entries();
        String written = c.written();
        HubAnswers.same(asked.name() + ".readBytes(String), of the text written", HubAnswers.read(c),
                HubAnswers.answer(() -> hex(f.readBytes(written)), index -> Case.codePoints(written, index)),
                differences);
    }

    /**
     * The contract's write again of a text refused for a length: read again under the case's options without the
     * three lengths, which count the value, its value is written by every format the case is asked of, and refused for
     * the case's constraint with its count. A text that is not of the format is refused again, and gives no value.
     */
    private static void again(Case c, List<Asked> formats, List<String> differences) {
        Map<String, Object> kept = c.options() == null ? new TreeMap<>() : new TreeMap<>(c.options());
        kept.keySet().removeAll(HubSuite.LENGTHS);
        BytesFormat reader = format(c.format(), kept.isEmpty() ? null : kept, null);
        Answer read = HubAnswers.answer(() -> hex(c.octets() != null ? reader.readBytes(c.octets(), 0,
                c.octets().length) : reader.readBytes(c.input())), index -> index);
        if (!read.isValue()) {
            HubAnswers.unread(read);
            return;
        }
        HubAnswers.again();
        byte[] value = HexFormat.of().parseHex(read.value());
        for (Asked asked : formats) {
            // The count judges no option, so the text refused counts the octets it reads again to.
            Entries.Points f = asked.entries();
            HubAnswers.same(asked.name() + ".count, read again", HubAnswers.counted(read),
                    HubAnswers.answer(() -> String.valueOf(c.octets() != null ? f.count(c.octets(), 0,
                            c.octets().length) : f.count(c.input(), 0, c.input().length())), index -> index),
                    differences);
            writes(asked, value, HubAnswers.refusal(c), differences);
        }
    }

    /** What a read into an array of {@code room} octets from 1 answered: the octets from 1 to the end it answered. */
    private static String into(int room, ToIntFunction<byte[]> read) {
        byte[] destination = new byte[room];
        int end = read.applyAsInt(destination);
        return HexFormat.of().formatHex(destination, 1, end);
    }

    /** What a quiet read into an array answered: the octets from 1 to its end, or empty where it refused. */
    private static Optional<String> tryInto(int room, Function<byte[], OptionalInt> read) {
        byte[] destination = new byte[room];
        OptionalInt end = read.apply(destination);
        return end.isPresent() ? Optional.of(HexFormat.of().formatHex(destination, 1, end.getAsInt()))
                : Optional.empty();
    }

    private static String hex(byte[] octets) {
        return HexFormat.of().formatHex(octets);
    }
}
