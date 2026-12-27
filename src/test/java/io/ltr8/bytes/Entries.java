package io.ltr8.bytes;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.bytes.HubAnswers.Answer;
import io.ltr8.bytes.HubAnswers.Answered;
import io.ltr8.bytes.HubAnswers.Kind;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Every read, write, check and count of a {@link BytesFormat}, one method of the same signature for each, through
 * which the runner asks the format. Each method tells its own name, the format's method it calls, to the case being
 * judged ({@link HubAnswers#judged}) and to the suite's count of it, as it is called; so a call swapped for another
 * tells the other's name, and the case's names fall short of what its shape asks.
 *
 * <p>A test may plant one entry point wrong: {@link #plant} names it, and whether its value or its refusal is made
 * wrong. A value is made wrong by one octet more, one character more, an index one more or one less, or a check
 * turned over; a refusal by its count, its index or its reason; a quiet read's refusal by an answer. The runner must
 * see each.
 */
final class Entries {

    /** The names of every entry point, the format's public reads, writes, checks and counts. */
    static final List<String> NAMES = List.of(
            "readBytes(CharSequence)", "readBytes(CharSequence, int, int)", "readBytes(byte[], int, int)",
            "readValue(CharSequence, BytesValue)", "readValue(CharSequence, int, int, BytesValue)",
            "readValue(byte[], int, int, BytesValue)",
            "readString(CharSequence)", "readString(CharSequence, int, int)", "readString(byte[], int, int)",
            "read(byte[], int, CharSequence)", "read(byte[], int, CharSequence, int, int)",
            "read(byte[], int, byte[], int, int)",
            "tryReadBytes(CharSequence)", "tryReadBytes(CharSequence, int, int)", "tryReadBytes(byte[], int, int)",
            "tryReadValue(CharSequence, BytesValue)", "tryReadValue(CharSequence, int, int, BytesValue)",
            "tryReadValue(byte[], int, int, BytesValue)",
            "tryReadString(CharSequence)", "tryReadString(CharSequence, int, int)", "tryReadString(byte[], int, int)",
            "tryRead(byte[], int, CharSequence)", "tryRead(byte[], int, CharSequence, int, int)",
            "tryRead(byte[], int, byte[], int, int)",
            "isValid(CharSequence)", "isValid(CharSequence, int, int)", "isValid(byte[], int, int)",
            "count(CharSequence, int, int)", "count(byte[], int, int)",
            "isWritable(CharSequence)", "isWritable(byte[])", "isWritable(byte[], int, int)",
            "write(StringBuilder, byte[])", "write(StringBuilder, byte[], int, int)", "write(StringBuilder, String)",
            "write(byte[], int, byte[], int, int)");

    /** The entry points a text is asked through: every read of a {@code CharSequence}, its count, and its write. */
    static final Set<String> OF_TEXT = Set.of(
            "readBytes(CharSequence)", "readBytes(CharSequence, int, int)", "readValue(CharSequence, BytesValue)",
            "readValue(CharSequence, int, int, BytesValue)", "readString(CharSequence)",
            "readString(CharSequence, int, int)", "read(byte[], int, CharSequence)",
            "read(byte[], int, CharSequence, int, int)", "tryReadBytes(CharSequence)",
            "tryReadBytes(CharSequence, int, int)", "tryReadValue(CharSequence, BytesValue)",
            "tryReadValue(CharSequence, int, int, BytesValue)", "tryReadString(CharSequence)",
            "tryReadString(CharSequence, int, int)", "tryRead(byte[], int, CharSequence)",
            "tryRead(byte[], int, CharSequence, int, int)", "isValid(CharSequence)", "isValid(CharSequence, int, int)",
            "count(CharSequence, int, int)", "isWritable(CharSequence)", "write(StringBuilder, String)");

    /** The entry points octets are asked through: every read of a {@code byte[]}, and its count. */
    static final Set<String> OF_OCTETS = Set.of(
            "readBytes(byte[], int, int)", "readValue(byte[], int, int, BytesValue)", "readString(byte[], int, int)",
            "read(byte[], int, byte[], int, int)", "tryReadBytes(byte[], int, int)",
            "tryReadValue(byte[], int, int, BytesValue)", "tryReadString(byte[], int, int)",
            "tryRead(byte[], int, byte[], int, int)", "isValid(byte[], int, int)", "count(byte[], int, int)");

    /** The entry points a value is asked through: every write of octets, and its checks. */
    static final Set<String> OF_VALUE = Set.of(
            "write(StringBuilder, byte[])", "write(StringBuilder, byte[], int, int)",
            "write(byte[], int, byte[], int, int)", "isWritable(byte[])", "isWritable(byte[], int, int)");

    /** How a planted entry point answers wrongly: which one, of its value or of its refusal, and by how much. */
    record Plant(String name, boolean refusal, int by) {
    }

    private static Plant plant;
    /** The names the case being judged was asked through, each under its format's name; null outside a case. */
    private static Set<String> asked;
    /** How often each entry point was asked over the suite. */
    private static final Map<String, Integer> COUNTED = new TreeMap<>();

    private final String format;
    private final BytesFormat f;

    Entries(String format, BytesFormat f) {
        this.format = format;
        this.f = f;
    }

    /** Plants {@code plant}, or none where it is null, for the entry points asked from now on. */
    static void plant(Plant plant) {
        Entries.plant = plant;
    }

    /** Starts the names of a case, to which every entry point asked tells its own; and answers the set. */
    static Set<String> begin(Set<String> names) {
        asked = names;
        return names;
    }

    static void end() {
        asked = null;
    }

    /** The count of each entry point asked since {@link #reset}. */
    static Map<String, Integer> counted() {
        return Map.copyOf(COUNTED);
    }

    static void reset() {
        COUNTED.clear();
    }

    // Asking

    private boolean planted(String name, boolean refusal) {
        return plant != null && plant.name().equals(name) && plant.refusal() == refusal;
    }

    private void told(String name) {
        if (!NAMES.contains(name)) {
            throw new IllegalStateException("fault of the reader: no entry point " + name);
        }
        COUNTED.merge(name, 1, Integer::sum);
        if (asked != null) {
            asked.add(format + "." + name);
        }
    }

    /** {@code call} under {@code name}, its refusal made wrong where that is planted. */
    private <T> T call(String name, Supplier<T> call) {
        told(name);
        try {
            return call.get();
        } catch (RuntimeException e) {
            throw planted(name, true) ? wrong(e) : e;
        }
    }

    /** A refusal other than {@code e} in one part: its count, its index, or its reason where it names no index. */
    private RuntimeException wrong(RuntimeException e) {
        int by = plant.by();
        if (e instanceof BytesConstraintException c) {
            return new BytesConstraintException(c.constraint(), c.count() + by, c.bound());
        }
        if (e instanceof BytesSyntaxException s) {
            return s.index() >= 0 ? new BytesSyntaxException(f.encoding(), s.reason(), s.index() + by, "", 0, 0)
                    : new BytesSyntaxException(f.encoding(), Reason.CHARACTER, 0, "", 0, 0);
        }
        if (e instanceof Answered a) {
            Answer was = a.answer;
            return new Answered(was.kind() == Kind.CONSTRAINT
                    ? new Answer(null, Kind.CONSTRAINT, was.name(), null, was.count() + by, was.bound())
                    : new Answer(null, was.kind(), was.name(), was.index() == null ? 0 : was.index() + by, null, null));
        }
        return new IllegalStateException("planted", e);
    }

    private byte[] octets(String name, byte[] read) {
        return planted(name, false) ? Arrays.copyOf(read, read.length + 1) : read;
    }

    private String text(String name, String read) {
        return planted(name, false) ? read + "A" : read;
    }

    private int end(String name, int end) {
        return planted(name, false) ? end + plant.by() : end;
    }

    private boolean check(String name, boolean answer) {
        return planted(name, !answer) ? !answer : answer;
    }

    private Optional<byte[]> quietOctets(String name, Optional<byte[]> read) {
        return read.isPresent() ? read.map(o -> octets(name, o))
                : planted(name, true) ? Optional.of(new byte[0]) : read;
    }

    private Optional<String> quietText(String name, Optional<String> read) {
        return read.isPresent() ? read.map(t -> text(name, t)) : planted(name, true) ? Optional.of("") : read;
    }

    private OptionalInt quietEnd(String name, OptionalInt read) {
        return read.isPresent() ? OptionalInt.of(end(name, read.getAsInt()))
                : planted(name, true) ? OptionalInt.of(1) : read;
    }

    private void written(String name, StringBuilder sink) {
        if (planted(name, false)) {
            sink.append('A');
        }
    }

    // The entry points, one for each of the format's

    byte[] readBytes(CharSequence text) {
        String n = "readBytes(CharSequence)";
        return octets(n, call(n, () -> f.readBytes(text)));
    }

    byte[] readBytes(CharSequence text, int from, int to) {
        String n = "readBytes(CharSequence, int, int)";
        return octets(n, call(n, () -> f.readBytes(text, from, to)));
    }

    byte[] readBytes(byte[] text, int from, int to) {
        String n = "readBytes(byte[], int, int)";
        return octets(n, call(n, () -> f.readBytes(text, from, to)));
    }

    byte[] readValue(CharSequence text, BytesValue<byte[]> value) {
        String n = "readValue(CharSequence, BytesValue)";
        return octets(n, call(n, () -> f.readValue(text, value)));
    }

    byte[] readValue(CharSequence text, int from, int to, BytesValue<byte[]> value) {
        String n = "readValue(CharSequence, int, int, BytesValue)";
        return octets(n, call(n, () -> f.readValue(text, from, to, value)));
    }

    byte[] readValue(byte[] text, int from, int to, BytesValue<byte[]> value) {
        String n = "readValue(byte[], int, int, BytesValue)";
        return octets(n, call(n, () -> f.readValue(text, from, to, value)));
    }

    String readString(CharSequence text) {
        String n = "readString(CharSequence)";
        return text(n, call(n, () -> f.readString(text)));
    }

    String readString(CharSequence text, int from, int to) {
        String n = "readString(CharSequence, int, int)";
        return text(n, call(n, () -> f.readString(text, from, to)));
    }

    String readString(byte[] text, int from, int to) {
        String n = "readString(byte[], int, int)";
        return text(n, call(n, () -> f.readString(text, from, to)));
    }

    int read(byte[] destination, int offset, CharSequence text) {
        String n = "read(byte[], int, CharSequence)";
        return end(n, call(n, () -> f.read(destination, offset, text)));
    }

    int read(byte[] destination, int offset, CharSequence text, int from, int to) {
        String n = "read(byte[], int, CharSequence, int, int)";
        return end(n, call(n, () -> f.read(destination, offset, text, from, to)));
    }

    int read(byte[] destination, int offset, byte[] text, int from, int to) {
        String n = "read(byte[], int, byte[], int, int)";
        return end(n, call(n, () -> f.read(destination, offset, text, from, to)));
    }

    Optional<byte[]> tryReadBytes(CharSequence text) {
        String n = "tryReadBytes(CharSequence)";
        return quietOctets(n, call(n, () -> f.tryReadBytes(text)));
    }

    Optional<byte[]> tryReadBytes(CharSequence text, int from, int to) {
        String n = "tryReadBytes(CharSequence, int, int)";
        return quietOctets(n, call(n, () -> f.tryReadBytes(text, from, to)));
    }

    Optional<byte[]> tryReadBytes(byte[] text, int from, int to) {
        String n = "tryReadBytes(byte[], int, int)";
        return quietOctets(n, call(n, () -> f.tryReadBytes(text, from, to)));
    }

    Optional<byte[]> tryReadValue(CharSequence text, BytesValue<byte[]> value) {
        String n = "tryReadValue(CharSequence, BytesValue)";
        return quietOctets(n, call(n, () -> f.tryReadValue(text, value)));
    }

    Optional<byte[]> tryReadValue(CharSequence text, int from, int to, BytesValue<byte[]> value) {
        String n = "tryReadValue(CharSequence, int, int, BytesValue)";
        return quietOctets(n, call(n, () -> f.tryReadValue(text, from, to, value)));
    }

    Optional<byte[]> tryReadValue(byte[] text, int from, int to, BytesValue<byte[]> value) {
        String n = "tryReadValue(byte[], int, int, BytesValue)";
        return quietOctets(n, call(n, () -> f.tryReadValue(text, from, to, value)));
    }

    Optional<String> tryReadString(CharSequence text) {
        String n = "tryReadString(CharSequence)";
        return quietText(n, call(n, () -> f.tryReadString(text)));
    }

    Optional<String> tryReadString(CharSequence text, int from, int to) {
        String n = "tryReadString(CharSequence, int, int)";
        return quietText(n, call(n, () -> f.tryReadString(text, from, to)));
    }

    Optional<String> tryReadString(byte[] text, int from, int to) {
        String n = "tryReadString(byte[], int, int)";
        return quietText(n, call(n, () -> f.tryReadString(text, from, to)));
    }

    OptionalInt tryRead(byte[] destination, int offset, CharSequence text) {
        String n = "tryRead(byte[], int, CharSequence)";
        return quietEnd(n, call(n, () -> f.tryRead(destination, offset, text)));
    }

    OptionalInt tryRead(byte[] destination, int offset, CharSequence text, int from, int to) {
        String n = "tryRead(byte[], int, CharSequence, int, int)";
        return quietEnd(n, call(n, () -> f.tryRead(destination, offset, text, from, to)));
    }

    OptionalInt tryRead(byte[] destination, int offset, byte[] text, int from, int to) {
        String n = "tryRead(byte[], int, byte[], int, int)";
        return quietEnd(n, call(n, () -> f.tryRead(destination, offset, text, from, to)));
    }

    boolean isValid(CharSequence text) {
        String n = "isValid(CharSequence)";
        return check(n, call(n, () -> f.isValid(text)));
    }

    boolean isValid(CharSequence text, int from, int to) {
        String n = "isValid(CharSequence, int, int)";
        return check(n, call(n, () -> f.isValid(text, from, to)));
    }

    boolean isValid(byte[] text, int from, int to) {
        String n = "isValid(byte[], int, int)";
        return check(n, call(n, () -> f.isValid(text, from, to)));
    }

    int count(CharSequence text, int from, int to) {
        String n = "count(CharSequence, int, int)";
        return end(n, call(n, () -> f.count(text, from, to)));
    }

    int count(byte[] text, int from, int to) {
        String n = "count(byte[], int, int)";
        return end(n, call(n, () -> f.count(text, from, to)));
    }

    boolean isWritable(CharSequence text) {
        String n = "isWritable(CharSequence)";
        return check(n, call(n, () -> f.isWritable(text)));
    }

    boolean isWritable(byte[] octets) {
        String n = "isWritable(byte[])";
        return check(n, call(n, () -> f.isWritable(octets)));
    }

    boolean isWritable(byte[] octets, int from, int to) {
        String n = "isWritable(byte[], int, int)";
        return check(n, call(n, () -> f.isWritable(octets, from, to)));
    }

    void write(StringBuilder sink, byte[] octets) {
        String n = "write(StringBuilder, byte[])";
        call(n, () -> {
            f.write(sink, octets);
            return null;
        });
        written(n, sink);
    }

    void write(StringBuilder sink, byte[] octets, int from, int to) {
        String n = "write(StringBuilder, byte[], int, int)";
        call(n, () -> {
            f.write(sink, octets, from, to);
            return null;
        });
        written(n, sink);
    }

    void write(StringBuilder sink, String text) {
        String n = "write(StringBuilder, String)";
        call(n, () -> {
            f.write(sink, text);
            return null;
        });
        written(n, sink);
    }

    int write(byte[] destination, int offset, byte[] octets, int from, int to) {
        String n = "write(byte[], int, byte[], int, int)";
        return end(n, call(n, () -> f.write(destination, offset, octets, from, to)));
    }

    /** The format asked. */
    BytesFormat format() {
        return f;
    }
}
