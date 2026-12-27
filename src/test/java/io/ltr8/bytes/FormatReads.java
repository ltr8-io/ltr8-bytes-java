package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesFormat.WriteRefusal;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;

/**
 * Every case of the hub's suite judged through a {@link BytesFormat} of the case's options, at each of its entry points:
 * {@code readBytes}, {@code readValue}, {@code readString} and the read into the caller's array, whole and over a
 * range, of a {@code String}, a {@code StringBuilder}, a {@code CharBuffer} and the octets of its UTF-8; their
 * {@code tryRead} forms and {@code isValid}; a refusal through the caller's {@link ReadRefusal}, held to the case's
 * reason and index; and each write, held to the case's text, of octets and of the text itself.
 */
final class FormatReads {

    private FormatReads() {
    }

    /** The format of the case's options, or null where it builds none, with the difference recorded. */
    static BytesFormat format(Case c, ReadRefusal refusal, List<String> differences) {
        BytesFormat.Builder builder = BytesFormat.builder()
                .encoding(BytesEncoding.valueOf(c.format().toUpperCase(Locale.ROOT)));
        if (c.option("length") != null) {
            builder.length(HubSuite.longValue(c.option("length")));
        }
        if (c.option("min_length") != null) {
            builder.minLength(HubSuite.longValue(c.option("min_length")));
        }
        if (c.option("max_length") != null) {
            builder.maxLength(HubSuite.longValue(c.option("max_length")));
        }
        if (c.option(HubVectorsTest.MISSING_PADDING) != null) {
            builder.allowMissingPadding((Boolean) c.option(HubVectorsTest.MISSING_PADDING));
        }
        if (refusal != null) {
            builder.readRefusal(refusal);
        }
        try {
            BytesFormat format = builder.build();
            if (c.refused() != null && c.refused().options()) {
                differences.add("the format was built, and the case refuses its options");
                return null;
            }
            return format;
        } catch (IllegalArgumentException e) {
            if (c.refused() == null || !c.refused().options()) {
                differences.add("building the format was refused: " + e.getMessage());
            }
            return null;
        }
    }

    static void judge(Case c, List<String> differences) {
        BytesFormat format = format(c, null, differences);
        if (format == null) {
            return;
        }
        if (c.value() != null) {
            written(format, HexFormat.of().parseHex((String) c.value()), c.written(), differences);
            return;
        }
        if (c.octets() != null) {
            octets(c, format, c.octets(), index -> index, differences);
            holds(c, format, holder(format).tryReadBytes(c.octets(), 0, c.octets().length), differences);
            return;
        }
        String text = c.input();
        String buffer = HubVectorsTest.BEFORE + text + HubVectorsTest.AFTER;
        int from = HubVectorsTest.BEFORE.length();
        int to = from + text.length();
        IntUnaryOperator whole = index -> Case.codePoints(text, index);
        IntUnaryOperator ranged = index -> Case.codePoints(text, index - from);
        List<HubVectorsTest.Read> reads = new ArrayList<>(List.of(
                new HubVectorsTest.Read("format.readBytes(String)", () -> format.readBytes(text), whole),
                new HubVectorsTest.Read("format.readBytes(CharBuffer)", () -> format.readBytes(CharBuffer.wrap(text)),
                        whole),
                new HubVectorsTest.Read("format.readBytes(String, from, to)", () -> format.readBytes(buffer, from, to),
                        ranged),
                new HubVectorsTest.Read("format.readBytes(StringBuilder, from, to)",
                        () -> format.readBytes(new StringBuilder(buffer), from, to), ranged),
                new HubVectorsTest.Read("format.readBytes(CharBuffer, from, to)",
                        () -> format.readBytes(CharBuffer.wrap(buffer), from, to), ranged),
                new HubVectorsTest.Read("format.readValue(String)",
                        () -> format.readValue(text, (octets, f, t) -> Arrays.copyOfRange(octets, f, t)), whole),
                new HubVectorsTest.Read("format.readValue(StringBuilder, from, to)",
                        () -> format.readValue(new StringBuilder(buffer), from, to,
                                (octets, f, t) -> Arrays.copyOfRange(octets, f, t)), ranged)));
        for (HubVectorsTest.Read read : reads) {
            read.judge(c, differences);
        }
        boolean accepts = c.accepted() != null;
        string(c, "format.readString(String)", () -> format.readString(text), text, whole, differences);
        string(c, "format.readString(StringBuilder, from, to)", () -> format.readString(new StringBuilder(buffer),
                from, to), text, ranged, differences);
        written(c, format, text, whole, differences);
        refusing("format.read(destination, offset, String, from, to)", c, text.length(), ranged,
                (destination, f) -> f.read(destination, 1, buffer, from, to), differences);
        refusing("format.read(destination, offset, StringBuilder)", c, text.length(), whole,
                (destination, f) -> f.read(destination, 1, new StringBuilder(text)), differences);
        HubVectorsTest.quiet("format.tryReadBytes", format.tryReadBytes(text), accepts, c, differences);
        HubVectorsTest.quiet("format.tryReadBytes(from, to)", format.tryReadBytes(buffer, from, to), accepts, c,
                differences);
        HubVectorsTest.quiet("format.tryReadValue(from, to)", format.tryReadValue(buffer, from, to,
                (octets, f, t) -> Arrays.copyOfRange(octets, f, t)), accepts, c, differences);
        HubVectorsTest.same("format.tryReadString", format.tryReadString(text).equals(accepts ? Optional.of(text)
                : Optional.empty()), true, differences);
        HubVectorsTest.same("format.tryReadString(from, to)", format.tryReadString(buffer, from, to)
                .equals(accepts ? Optional.of(text) : Optional.empty()), true, differences);
        tryInto("format.tryRead(destination, offset, String, from, to)", c, text.length(),
                (destination) -> format.tryRead(destination, 1, buffer, from, to), differences);
        HubVectorsTest.same("format.isValid", format.isValid(text), accepts, differences);
        HubVectorsTest.same("format.isValid(from, to)", format.isValid(buffer, from, to), accepts, differences);
        if (StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            byte[] octets = text.getBytes(StandardCharsets.UTF_8);
            octets(c, format, octets, index -> {
                if (index < octets.length && (octets[index] & 0xC0) == 0x80) {
                    throw new IllegalArgumentException("the index " + index + " is inside a character");
                }
                return (int) new String(octets, 0, index, StandardCharsets.UTF_8).codePoints().count();
            }, differences);
        }
        holds(c, format, holder(format).tryReadBytes(text), differences);
    }

    /** A format of {@code format}'s encoding and reading, whose bound is the greatest, so that it reads what it can. */
    private static BytesFormat holder(BytesFormat format) {
        return BytesFormat.builder().encoding(format.encoding()).allowMissingPadding(format.allowMissingPadding())
                .maxLength(134_217_728).build();
    }

    /** Every read of the octets {@code text}, as an array of its own and as a range of a larger one. */
    private static void octets(Case c, BytesFormat format, byte[] text, IntUnaryOperator characters,
            List<String> differences) {
        octets(c, format, text, 0, text.length, "byte[]", characters, differences);
        byte[] before = HubVectorsTest.BEFORE.getBytes(StandardCharsets.UTF_8);
        byte[] after = HubVectorsTest.AFTER.getBytes(StandardCharsets.UTF_8);
        byte[] buffer = Arrays.copyOf(before, before.length + text.length + after.length);
        System.arraycopy(text, 0, buffer, before.length, text.length);
        System.arraycopy(after, 0, buffer, before.length + text.length, after.length);
        octets(c, format, buffer, before.length, before.length + text.length, "a range of byte[]",
                index -> characters.applyAsInt(index - before.length), differences);
    }

    private static void octets(Case c, BytesFormat format, byte[] buffer, int from, int to, String of,
            IntUnaryOperator characters, List<String> differences) {
        boolean accepts = c.accepted() != null;
        new HubVectorsTest.Read("format.readBytes(" + of + ")", () -> format.readBytes(buffer, from, to), characters)
                .judge(c, differences);
        new HubVectorsTest.Read("format.readValue(" + of + ")", () -> format.readValue(buffer, from, to,
                (octets, f, t) -> Arrays.copyOfRange(octets, f, t)), characters).judge(c, differences);
        String text = new String(buffer, from, to - from, StandardCharsets.ISO_8859_1);
        string(c, "format.readString(" + of + ")", () -> format.readString(buffer, from, to), text, characters,
                differences);
        refusing("format.read(destination, offset, " + of + ")", c, to - from, characters,
                (destination, f) -> f.read(destination, 1, buffer, from, to), differences);
        tryInto("format.tryRead(destination, offset, " + of + ")", c, to - from,
                (destination) -> format.tryRead(destination, 1, buffer, from, to), differences);
        HubVectorsTest.quiet("format.tryReadBytes(" + of + ")", format.tryReadBytes(buffer, from, to), accepts, c,
                differences);
        HubVectorsTest.quiet("format.tryReadValue(" + of + ")", format.tryReadValue(buffer, from, to,
                (octets, f, t) -> Arrays.copyOfRange(octets, f, t)), accepts, c, differences);
        HubVectorsTest.same("format.tryReadString(" + of + ")", format.tryReadString(buffer, from, to)
                .equals(accepts ? Optional.of(text) : Optional.empty()), true, differences);
        HubVectorsTest.same("format.isValid(" + of + ")", format.isValid(buffer, from, to), accepts, differences);
    }

    /** A read of the text as given, held to the case as {@code readBytes} is, and answering the text itself. */
    private static void string(Case c, String name, Supplier<String> call, String text,
            IntUnaryOperator characters, List<String> differences) {
        String[] read = {null};
        new HubVectorsTest.Read(name, () -> {
            read[0] = call.get();
            return c.accepted() == null ? new byte[0] : HexFormat.of().parseHex((String) c.accepted());
        }, characters).judge(c, differences);
        if (c.accepted() != null && read[0] != null && !read[0].equals(text)) {
            differences.add(HubSuite.differs(name, text, read[0]));
        }
    }

    /**
     * A write of the text itself: appended as given where the case accepts it, and otherwise refused with the read's
     * reason and index, the index into the text, and nothing appended.
     */
    private static void written(Case c, BytesFormat format, String text, IntUnaryOperator characters,
            List<String> differences) {
        StringBuilder sink = new StringBuilder("x");
        new HubVectorsTest.Read("format.write(StringBuilder, String)", () -> {
            format.write(sink, text);
            return c.accepted() == null ? new byte[0] : HexFormat.of().parseHex((String) c.accepted());
        }, characters).judge(c, differences);
        if (format.isWritable(text) != (c.accepted() != null)) {
            differences.add("format.isWritable(text) answered " + format.isWritable(text));
        }
        String expected = c.accepted() != null ? "x" + text : "x";
        if (!sink.toString().equals(expected)) {
            differences.add(HubSuite.differs("format.write(StringBuilder, String)", expected, sink.toString()));
        }
        if (c.accepted() == null) {
            Handed handed = new Handed();
            BytesFormat recording = Readings.writing(format, handed);
            handed.refused(() -> recording.write(new StringBuilder(), text));
            boolean syntax = handed.text == text && handed.format == recording && handed.constraint == null;
            if (handed.what == null || !(syntax || handed.length(recording, -1))) {
                differences.add("format.write(StringBuilder, String)'s refusal was handed " + handed);
            }
        }
    }

    /** A write's refusal that records what it is handed, the text and the format by identity. */
    private static final class Handed implements WriteRefusal {

        CharSequence text;
        BytesFormat format;
        Constraint constraint;
        long count = -1;
        long bound = -1;
        String what;

        @Override
        public RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason, int index) {
            this.text = text;
            this.format = format;
            what = "syntax " + reason + " " + index;
            return Readings.ANSWERED;
        }

        @Override
        public RuntimeException length(BytesFormat format, Constraint constraint, long count, long bound) {
            this.format = format;
            this.constraint = constraint;
            this.count = count;
            this.bound = bound;
            what = "length " + constraint + " " + count + " " + bound;
            return Readings.ANSWERED;
        }

        /**
         * Whether it was handed {@code format}, a length refusal of {@code count} octets, or of any where it is -1,
         * and the bound the accessor the constraint names answers.
         */
        boolean length(BytesFormat format, long count) {
            return this.format == format && text == null && this.count >= 0 && (count < 0 || this.count == count)
                    && constraint != null
                    && bound == switch (constraint) {
                        case MIN_LENGTH -> format.minLength();
                        case MAX_LENGTH -> format.maxLength();
                        case LENGTH -> format.length().orElse(-1);
                    };
        }

        /** Runs {@code write}, which must be refused through this refusal. */
        void refused(Runnable write) {
            text = null;
            format = null;
            constraint = null;
            count = -1;
            bound = -1;
            what = null;
            try {
                write.run();
                what = "nothing: the write was not refused";
            } catch (RuntimeException e) {
                if (e != Readings.ANSWERED) {
                    throw e;
                }
            }
        }

        @Override
        public String toString() {
            return what + " of " + (text == null ? "no text" : "a text");
        }
    }

    /** A read into the caller's array, through a format whose refusal is {@code refusal}. */
    @FunctionalInterface
    private interface Into {
        int read(byte[] destination, BytesFormat format);
    }

    /** What a refusal of {@link #refusing} throws, so that what it was handed is told from any other exception. */
    private static final class Recorded extends RuntimeException {
        final String answered;

        Recorded(String answered) {
            super(answered, null, false, false);
            this.answered = answered;
        }
    }

    /**
     * Asks {@code into} of a format whose refusal throws what it was handed, and holds that to the case: the reason and
     * index a syntax refusal names, which {@code characters} counts as the case does, or the option broken.
     */
    private static void refusing(String name, Case c, int length, IntUnaryOperator characters, Into into,
            List<String> differences) {
        ReadRefusal refusal = new ReadRefusal() {
            @Override
            public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                    int index) {
                return new Recorded(reason + (index < 0 ? "" : " at " + characters.applyAsInt(index)));
            }

            @Override
            public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint,
                    long count, long bound) {
                return new Recorded("the constraint " + constraint.name());
            }
        };
        List<String> none = new ArrayList<>();
        BytesFormat format = format(c, refusal, none);
        byte[] destination = new byte[length + 2];
        String answered;
        int end = -1;
        try {
            end = into.read(destination, format);
            answered = null;
        } catch (Recorded recorded) {
            answered = recorded.answered;
        } catch (RuntimeException e) {
            differences.add(name + " raised " + e + ", expected " + HubVectorsTest.answer(c));
            return;
        }
        if (c.accepted() != null) {
            String read = answered != null ? answered : HexFormat.of().formatHex(destination, 1, end);
            if (!c.accepted().equals(read)) {
                differences.add(name + " answered " + read + ", expected " + HubVectorsTest.answer(c));
            }
            return;
        }
        HubSuite.Refusal expected = c.refused();
        String wanted = expected.constraint() != null
                ? "the constraint " + expected.constraint().toUpperCase(Locale.ROOT)
                : expected.reason() + (expected.index() == null ? "" : " at " + expected.index());
        if (!wanted.equals(answered)) {
            differences.add(name + " answered " + (answered != null ? answered : "the end " + end) + ", expected "
                    + HubVectorsTest.answer(c));
        }
    }

    @FunctionalInterface
    private interface TryInto {
        OptionalInt read(byte[] destination);
    }

    private static void tryInto(String name, Case c, int length, TryInto into, List<String> differences) {
        byte[] destination = new byte[length + 2];
        OptionalInt end = into.read(destination);
        if (end.isPresent() != (c.accepted() != null)) {
            differences.add(name + (end.isPresent() ? " accepted" : " refused") + ", expected "
                    + HubVectorsTest.answer(c));
        } else if (end.isPresent() && !HexFormat.of().formatHex(destination, 1, end.getAsInt()).equals(c.accepted())) {
            differences.add(HubSuite.differs(name, c.accepted(), HexFormat.of().formatHex(destination, 1,
                    end.getAsInt())));
        }
    }

    /**
     * Asks the format's options of {@code held}, the octets the text is read to by a format of none, and writes them.
     */
    private static void holds(Case c, BytesFormat format, Optional<byte[]> held, List<String> differences) {
        if (c.accepted() != null) {
            byte[] read = HexFormat.of().parseHex((String) c.accepted());
            if (!format.isWritable(read)) {
                differences.add("format.isWritable refused octets the case accepts, for " + Formats.refusedFor(format,
                        read));
            }
            written(format, read, c.written(), differences);
        } else if (c.refused().constraint() != null) {
            Optional<Constraint> broken = held.flatMap(o -> Formats.refusedFor(format, o));
            if (held.isPresent() && broken.map(b -> !HubVectorsTest.names(b, c.refused().constraint())).orElse(true)) {
                differences.add(HubSuite.differs("format.isWritable", c.refused().constraint(), broken));
            }
            if (held.isPresent()) {
                StringBuilder sink = new StringBuilder();
                try {
                    format.write(sink, held.get());
                    differences.add("format.write wrote octets the case refuses: " + sink);
                } catch (BytesConstraintException e) {
                    if (!HubVectorsTest.names(e.constraint(), c.refused().constraint()) || sink.length() != 0) {
                        differences.add("format.write refused " + e.constraint() + ", expected "
                                + HubVectorsTest.answer(c));
                    }
                }
                byte[] octets = held.get();
                Handed handed = new Handed();
                BytesFormat recording = Readings.writing(format, handed);
                handed.refused(() -> recording.write(sink, octets));
                if (!handed.length(recording, octets.length) || sink.length() != 0) {
                    differences.add("format.write's refusal was handed " + handed);
                }
                handed.refused(() -> recording.write(new byte[0], 0, octets, 0, octets.length));
                if (!handed.length(recording, octets.length)) {
                    differences.add("format.write(destination, offset)'s refusal was handed " + handed);
                }
            }
        }
    }

    /** Each write of {@code octets}, held to {@code expected}, the case's text: to a sink and into an array. */
    static void written(BytesFormat format, byte[] octets, String expected, List<String> differences) {
        if (expected == null) {
            return;
        }
        StringBuilder sink = new StringBuilder("x");
        format.write(sink, octets);
        if (!sink.toString().equals("x" + expected)) {
            differences.add(HubSuite.differs("format.write", "x" + expected, sink.toString()));
        }
        byte[] padded = new byte[octets.length + 4];
        System.arraycopy(octets, 0, padded, 2, octets.length);
        sink.setLength(0);
        format.write(sink, padded, 2, 2 + octets.length);
        if (!sink.toString().equals(expected)) {
            differences.add(HubSuite.differs("format.write(from, to)", expected, sink.toString()));
        }
        byte[] destination = new byte[expected.length() + 5];
        int end = format.write(destination, 3, padded, 2, 2 + octets.length);
        String into = new String(destination, 3, end - 3, StandardCharsets.US_ASCII);
        if (end != 3 + expected.length() || !into.equals(expected)) {
            differences.add(HubSuite.differs("format.write(destination, offset)", expected, into));
        }
    }
}
