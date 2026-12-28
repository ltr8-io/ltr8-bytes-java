package io.ltr8.bytes;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.bytes.HubAnswers.Answer;
import io.ltr8.bytes.HubAnswers.Answered;
import io.ltr8.bytes.HubAnswers.Kind;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.CharBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Every read, write, check and count of a {@link BytesFormat}, through which the runner asks the format. {@link Points}
 * declares each, of the same name and parameters, and holds no code: every call goes to one handler, which finds the
 * format's method by the name and the parameter types of the point called, and calls it with the arguments as given.
 * The call is counted under the method called, as it is called, so a call swapped for a sibling is counted under the
 * sibling's, and a call of the format made around the handler under none.
 *
 * <p>A call is counted under its site: its name, the host type of a {@code CharSequence} it is handed, and whether it
 * reads or writes a whole sequence or a range of a larger one, as {@code readBytes(CharSequence, int, int)[CharBuffer,
 * a range]}. The case being judged ({@link HubAnswers#judged}) and the suite's count of each site are told it as it is
 * called, so a site turned to another host type, or a whole sequence asked in place of a range, falls short of what
 * the case's shape asks.
 *
 * <p>A test may plant one site wrong, of one format asked ({@link #plant}). A value is made wrong by one octet more,
 * one character more, an end one more or one less, or a check turned over; a syntax refusal by its index or its reason;
 * a constraint refusal by its count; a quiet refusal by an answer. A range is made wrong by reading from 0, or to the
 * end of the sequence; a write to a sink by clearing the sink first. Each plant counts where it took ({@link #took}),
 * and the runner must see each.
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

    /**
     * The sites a text is asked at: every read of a {@code CharSequence}, of a {@code String}, a {@code StringBuilder}
     * or a {@code CharBuffer}, whole or a range; its count; its check; and its write.
     */
    static final List<String> OF_TEXT = List.of(
            "readBytes(CharSequence)[String]", "readBytes(CharSequence)[CharBuffer]",
            "readBytes(CharSequence, int, int)[String, a range]",
            "readBytes(CharSequence, int, int)[StringBuilder, a range]",
            "readBytes(CharSequence, int, int)[CharBuffer, a range]",
            "readValue(CharSequence, BytesValue)[String]",
            "readValue(CharSequence, int, int, BytesValue)[StringBuilder, a range]",
            "readString(CharSequence)[String]", "readString(CharSequence, int, int)[StringBuilder, a range]",
            "read(byte[], int, CharSequence)[StringBuilder]",
            "read(byte[], int, CharSequence, int, int)[String, a range]",
            "tryReadBytes(CharSequence)[String]", "tryReadBytes(CharSequence, int, int)[String, a range]",
            "tryReadValue(CharSequence, BytesValue)[String]",
            "tryReadValue(CharSequence, int, int, BytesValue)[String, a range]",
            "tryReadString(CharSequence)[String]", "tryReadString(CharSequence, int, int)[String, a range]",
            "tryRead(byte[], int, CharSequence)[String]",
            "tryRead(byte[], int, CharSequence, int, int)[String, a range]",
            "isValid(CharSequence)[String]", "isValid(CharSequence, int, int)[String, a range]",
            "count(CharSequence, int, int)[String, a range]", "isWritable(CharSequence)[String]",
            "write(StringBuilder, String)");

    /** The sites octets are asked at: every read of a {@code byte[]} and its count, of a whole array and of a range. */
    static final List<String> OF_OCTETS = List.of(
            "readBytes(byte[], int, int)", "readValue(byte[], int, int, BytesValue)", "readString(byte[], int, int)",
            "read(byte[], int, byte[], int, int)", "tryReadBytes(byte[], int, int)",
            "tryReadValue(byte[], int, int, BytesValue)", "tryReadString(byte[], int, int)",
            "tryRead(byte[], int, byte[], int, int)", "isValid(byte[], int, int)", "count(byte[], int, int)").stream()
            .flatMap(name -> Stream.of(name + "[whole]", name + "[a range]")).toList();

    /** The sites a value is asked at: every write of octets, and its checks. */
    static final List<String> OF_VALUE = List.of(
            "write(StringBuilder, byte[])", "write(StringBuilder, byte[], int, int)[a range]",
            "write(byte[], int, byte[], int, int)[a range]", "isWritable(byte[])",
            "isWritable(byte[], int, int)[a range]");

    /** The count of a text, and of octets, refused for a length and read again without the lengths. */
    static final String AGAIN_OF_TEXT = "count(CharSequence, int, int)[String, whole]";
    static final String AGAIN_OF_OCTETS = "count(byte[], int, int)[whole]";

    /**
     * The format's methods by their names: every public method of an instance that takes an argument, each under the
     * name of its own signature, in a map no line after this one can change. A name that held another's method would
     * still be counted under the method called; {@link #misfiled} holds each name to its own.
     */
    private static final Map<String, Method> METHODS = Map.copyOf(Arrays.stream(BytesFormat.class.getMethods())
            .filter(m -> m.getDeclaringClass() == BytesFormat.class && !Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() > 0)
            .collect(Collectors.toMap(Entries::name, m -> m)));

    /**
     * Every read, write, check and count of {@link BytesFormat}, of the same name and parameters, and the format asked.
     * An implementation is made only by {@link Entries#of}.
     */
    interface Points {
        byte[] readBytes(CharSequence text);

        byte[] readBytes(CharSequence text, int from, int to);

        byte[] readBytes(byte[] text, int from, int to);

        <T> T readValue(CharSequence text, BytesValue<T> value);

        <T> T readValue(CharSequence text, int from, int to, BytesValue<T> value);

        <T> T readValue(byte[] text, int from, int to, BytesValue<T> value);

        String readString(CharSequence text);

        String readString(CharSequence text, int from, int to);

        String readString(byte[] text, int from, int to);

        int read(byte[] destination, int offset, CharSequence text);

        int read(byte[] destination, int offset, CharSequence text, int from, int to);

        int read(byte[] destination, int offset, byte[] text, int from, int to);

        Optional<byte[]> tryReadBytes(CharSequence text);

        Optional<byte[]> tryReadBytes(CharSequence text, int from, int to);

        Optional<byte[]> tryReadBytes(byte[] text, int from, int to);

        <T> Optional<T> tryReadValue(CharSequence text, BytesValue<T> value);

        <T> Optional<T> tryReadValue(CharSequence text, int from, int to, BytesValue<T> value);

        <T> Optional<T> tryReadValue(byte[] text, int from, int to, BytesValue<T> value);

        Optional<String> tryReadString(CharSequence text);

        Optional<String> tryReadString(CharSequence text, int from, int to);

        Optional<String> tryReadString(byte[] text, int from, int to);

        OptionalInt tryRead(byte[] destination, int offset, CharSequence text);

        OptionalInt tryRead(byte[] destination, int offset, CharSequence text, int from, int to);

        OptionalInt tryRead(byte[] destination, int offset, byte[] text, int from, int to);

        boolean isValid(CharSequence text);

        boolean isValid(CharSequence text, int from, int to);

        boolean isValid(byte[] text, int from, int to);

        int count(CharSequence text, int from, int to);

        int count(byte[] text, int from, int to);

        boolean isWritable(CharSequence text);

        boolean isWritable(byte[] octets);

        boolean isWritable(byte[] octets, int from, int to);

        void write(StringBuilder sink, byte[] octets);

        void write(StringBuilder sink, byte[] octets, int from, int to);

        void write(StringBuilder sink, String text);

        int write(byte[] destination, int offset, byte[] octets, int from, int to);

        /** The format asked, which is no entry point. */
        BytesFormat format();
    }

    /** How a plant makes a site answer wrongly. */
    enum Wrong {
        /** Its value: one octet more, one character more, an end moved by {@code by}, a true check false. */
        VALUE,
        /** Its syntax refusal: the index moved by {@code by}, or {@code CHARACTER} at 0 where it names none. */
        SYNTAX,
        /** Its constraint refusal: the count moved by {@code by}. */
        CONSTRAINT,
        /** Its quiet refusal: an answer in place of none, and a false check true. */
        REFUSED,
        /** Its range read or written from 0. */
        FROM,
        /** Its range read or written to the end of the sequence. */
        TO,
        /** Its sink cleared before it writes. */
        SINK
    }

    /** A site of one format asked, planted to answer wrongly in one way, by how much. */
    record Plant(String format, String site, Wrong wrong, int by) {
    }

    private static Plant plant;
    private static int took;
    /** The sites the case being judged was asked at, each under its format's name; null outside a case. */
    private static Set<String> asked;
    /** How often each site was asked over the suite. */
    private static final Map<String, Integer> COUNTED = new TreeMap<>();

    private Entries() {
    }

    /** The entry points of {@code f}, each telling its site under {@code format}, the name of the format asked. */
    static Points of(String format, BytesFormat f) {
        return (Points) Proxy.newProxyInstance(Points.class.getClassLoader(), new Class<?>[] {Points.class},
                (proxy, point, args) -> {
                    if (point.getDeclaringClass() == Object.class) {
                        return switch (point.getName()) {
                            case "equals" -> proxy == args[0];
                            case "hashCode" -> System.identityHashCode(proxy);
                            default -> "the entry points of " + format;
                        };
                    }
                    return point.getName().equals("format") && args == null ? f : ask(format, f, point, args);
                });
    }

    /** Plants {@code plant}, or none where it is null, for the sites asked from now on; and counts none taken. */
    static void plant(Plant plant) {
        Entries.plant = plant;
        took = 0;
    }

    /** How often the plant has taken since it was planted: each time it made an answer or a call other than it was. */
    static int took() {
        return took;
    }

    /** Starts the sites of a case, to which every entry point asked tells its own; and answers the set. */
    static Set<String> begin(Set<String> sites) {
        asked = sites;
        return sites;
    }

    static void end() {
        asked = null;
    }

    /** The count of each site asked since {@link #reset}. */
    static Map<String, Integer> counted() {
        return Map.copyOf(COUNTED);
    }

    static void reset() {
        COUNTED.clear();
    }

    /** The name of the entry point of a site, without its host type and its range. */
    static String base(String site) {
        return site.substring(0, site.indexOf(')') + 1);
    }

    /** The names of the format's reads, writes, checks and counts, found by reflection: those of {@link #NAMES}. */
    static Set<String> reflected() {
        return Set.copyOf(METHODS.keySet());
    }

    /** The format's methods the handler calls, by the names it looks them up under. */
    static Map<String, Method> methods() {
        return METHODS;
    }

    /** The names of {@code methods} that hold a method of another signature than their own. */
    static List<String> misfiled(Map<String, Method> methods) {
        return methods.entrySet().stream().filter(e -> !name(e.getValue()).equals(e.getKey())).map(Map.Entry::getKey)
                .sorted().toList();
    }

    /** The names of {@link Points}' entry points, which must be the format's. */
    static Set<String> points() {
        return Arrays.stream(Points.class.getMethods()).filter(m -> !m.getName().equals("format"))
                .map(Entries::name).collect(Collectors.toCollection(TreeSet::new));
    }

    /** A method's name and the simple names of its parameter types, as {@code read(byte[], int, CharSequence)}. */
    private static String name(Method m) {
        return m.getName() + Arrays.stream(m.getParameterTypes()).map(Class::getSimpleName)
                .collect(Collectors.joining(", ", "(", ")"));
    }

    // Asking

    /** Where a method's range begins: the first of the last two {@code int}s that follow its text, or -1. */
    private static int range(Class<?>[] types) {
        for (int i = types.length - 2; i >= 1; i--) {
            if (types[i] == int.class && types[i + 1] == int.class
                    && (types[i - 1] == CharSequence.class || types[i - 1] == byte[].class)) {
                return i;
            }
        }
        return -1;
    }

    private static int length(Object sequence) {
        return sequence instanceof CharSequence text ? text.length() : ((byte[]) sequence).length;
    }

    /** The site of a call: its name, the host type of a {@code CharSequence}, and whether its range is whole. */
    static String site(Method method, Object[] args) {
        Class<?>[] types = method.getParameterTypes();
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < types.length; i++) {
            if (types[i] == CharSequence.class) {
                parts.add(args[i] instanceof CharBuffer ? "CharBuffer" : args[i].getClass().getSimpleName());
            }
        }
        int r = range(types);
        if (r >= 0) {
            parts.add((int) args[r] == 0 && (int) args[r + 1] == length(args[r - 1]) ? "whole" : "a range");
        }
        return name(method) + (parts.isEmpty() ? "" : "[" + String.join(", ", parts) + "]");
    }

    private static boolean planted(String format, String site, Wrong wrong) {
        return plant != null && plant.format().equals(format) && plant.site().equals(site) && plant.wrong() == wrong;
    }

    private static void told(String format, String site) {
        if (!NAMES.contains(base(site))) {
            throw new IllegalStateException("fault of the reader: no entry point " + base(site));
        }
        COUNTED.merge(site, 1, Integer::sum);
        if (asked != null) {
            asked.add(format + "." + site);
        }
    }

    /** The call of {@code point} with {@code args}: of the format's method of the point's name, as given. */
    private static Object ask(String format, BytesFormat f, Method point, Object[] args) throws Throwable {
        Method method = METHODS.get(name(point));
        if (method == null) {
            throw new IllegalStateException("fault of the reader: the format has no " + name(point));
        }
        return call(format, f, method, args.clone());
    }

    /**
     * The call of the format's {@code method} with {@code given}, told under the site of the method called and the
     * arguments it is called with, and planted where it is. Every call of the format goes through here, so a call
     * that tells no site, or another method's, is a call of no entry point or of another.
     */
    private static Object call(String format, BytesFormat f, Method method, Object[] given) throws Throwable {
        String site = site(method, given);
        told(format, site);
        int r = range(method.getParameterTypes());
        if (r >= 0 && planted(format, site, Wrong.FROM) && (int) given[r] != 0) {
            given[r] = 0;
            took++;
        }
        if (r >= 0 && planted(format, site, Wrong.TO) && (int) given[r + 1] != length(given[r - 1])) {
            given[r + 1] = length(given[r - 1]);
            took++;
        }
        if (given[0] instanceof StringBuilder sink && planted(format, site, Wrong.SINK) && !sink.isEmpty()) {
            sink.setLength(0);
            took++;
        }
        Object answer;
        try {
            answer = method.invoke(f, given);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException refusal ? wrong(format, site, f, refusal) : e.getCause();
        }
        return answered(format, site, given, answer);
    }

    /** A refusal other than {@code e} in one part, where that is planted: its count, its index, or its reason. */
    private static RuntimeException wrong(String format, String site, BytesFormat f, RuntimeException e) {
        if (plant == null) {
            return e;
        }
        int by = plant.by();
        if (planted(format, site, Wrong.CONSTRAINT)) {
            if (e instanceof BytesConstraintException c) {
                took++;
                return new BytesConstraintException(c.constraint(), c.count() + by, c.bound());
            }
            if (e instanceof Answered a && a.answer.kind() == Kind.CONSTRAINT) {
                took++;
                Answer was = a.answer;
                return new Answered(new Answer(null, Kind.CONSTRAINT, was.name(), null, was.count() + by, was.bound()));
            }
        }
        if (planted(format, site, Wrong.SYNTAX)) {
            if (e instanceof BytesSyntaxException s) {
                took++;
                return s.index() >= 0 ? new BytesSyntaxException(f.encoding(), s.reason(), s.index() + by, "", 0, 0)
                        : new BytesSyntaxException(f.encoding(), Reason.CHARACTER, 0, "", 0, 0);
            }
            if (e instanceof Answered a && a.answer.kind() == Kind.SYNTAX) {
                took++;
                Answer was = a.answer;
                return new Answered(was.index() == null ? Answer.syntax("CHARACTER", 0)
                        : Answer.syntax(was.name(), was.index() + by));
            }
        }
        return e;
    }

    /** {@code answer}, made wrong where that is planted: its value, or a quiet refusal answered. */
    private static Object answered(String format, String site, Object[] given, Object answer) {
        boolean value = planted(format, site, Wrong.VALUE);
        boolean refused = planted(format, site, Wrong.REFUSED);
        if (!value && !refused) {
            return answer;
        }
        int by = plant.by();
        Object wrong = switch (answer) {
            case null -> {
                if (value) {
                    ((StringBuilder) given[0]).append('A');
                }
                yield null;
            }
            case byte[] octets -> value ? Arrays.copyOf(octets, octets.length + 1) : octets;
            case String text -> value ? text + "A" : text;
            case Integer end -> value ? end + by : end;
            case Boolean check -> check ? !value : refused;
            case Optional<?> quiet when quiet.isPresent() -> value ? quiet.map(Entries::more) : quiet;
            case Optional<?> quiet -> refused ? Optional.of(base(site).startsWith("tryReadString(") ? "" : new byte[0])
                    : quiet;
            case OptionalInt quiet when quiet.isPresent() -> value ? OptionalInt.of(quiet.getAsInt() + by) : quiet;
            case OptionalInt quiet -> refused ? OptionalInt.of(1) : quiet;
            default -> throw new IllegalStateException("fault of the reader: an answer of no kind planted, " + answer);
        };
        if (answer == null ? value : !Objects.equals(wrong, answer)) {
            took++;
        }
        return wrong;
    }

    private static Object more(Object read) {
        return read instanceof byte[] octets ? Arrays.copyOf(octets, octets.length + 1) : read + "A";
    }
}
