package io.ltr8.bytes.tie;

import static java.lang.invoke.MethodType.methodType;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.ltr8.bytes.BytesConstraintException;
import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesEncoding;
import io.ltr8.bytes.BytesFormat;
import io.ltr8.bytes.BytesFormat.WriteRefusal;
import io.ltr8.bytes.BytesSyntaxException;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.bytes.BytesValue;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A caller shaped as TSON's tie: a type's facets, as TSON's {@code binary.bytes_type} record holds them, made into one
 * configured format, and a field's Java type bound to method handles on it, {@code (CharSequence)T} and
 * {@code (StringBuilder,T)void}, found by their signatures and with no table or name: the one public method of each
 * shape, so that the read of a {@code byte[]} and a {@code String} and their writes are found whatever they are called.
 * A type of the caller's own is read through the one {@code (CharSequence, V)} read that takes its value function, with
 * the function inserted when the tie is made, and written through the one {@code (StringBuilder, parts…)void} write of
 * its parts, the record's components, in order. No part of it is the library's; the record copies the shape of TSON's
 * {@code BytesType}, but for its type chain, and nothing of TSON is used.
 */
class TsonTieTest {

    // The facets, as TSON's record holds them.

    enum Encoding {
        BASE64, BASE64URL, BASE32, HEX
    }

    record BytesType(Encoding encoding, Optional<Long> length, Optional<Long> minLength, Optional<Long> maxLength) {
    }

    // The facets made into one configured format.

    static BytesFormat configure(BytesType facets) {
        BytesFormat.Builder builder = BytesFormat.builder().encoding(switch (facets.encoding()) {
            case BASE64 -> BytesEncoding.BASE64;
            case BASE64URL -> BytesEncoding.BASE64URL;
            case BASE32 -> BytesEncoding.BASE32;
            case HEX -> BytesEncoding.BASE16;
        });
        facets.length().ifPresent(builder::length);
        facets.minLength().ifPresent(builder::minLength);
        facets.maxLength().ifPresent(builder::maxLength);
        return builder.build();
    }

    // The tie: a Java type to its read and its write, each a method handle bound to the format.

    record Tie(MethodHandle read, MethodHandle write) {
    }

    private static final MethodHandles.Lookup PUBLIC = MethodHandles.publicLookup();

    /**
     * The read and the write of {@code type} on {@code format}, found by their signatures alone, whatever their names:
     * the one public {@code (CharSequence)T} and the one public {@code (StringBuilder,T)void}. The quiet reads and the
     * checks, {@code tryRead…}, {@code isValid} and {@code isWritable}, are told apart by name and left out.
     *
     * @throws NoSuchMethodException where the format has no read or no write of {@code type}
     * @throws IllegalStateException where it has more than one of either shape
     */
    static Tie tie(Object format, Class<?> type) throws ReflectiveOperationException {
        Class<?> of = format.getClass();
        List<Method> reads = new ArrayList<>();
        List<Method> writes = new ArrayList<>();
        for (Method method : of.getMethods()) {
            if (quiet(method)) {
                continue;
            }
            List<Class<?>> parameters = List.of(method.getParameterTypes());
            if (method.getReturnType() == type && parameters.equals(List.of(CharSequence.class))) {
                reads.add(method);
            }
            if (method.getReturnType() == void.class && parameters.equals(List.of(StringBuilder.class, type))) {
                writes.add(method);
            }
        }
        if (reads.isEmpty() || writes.isEmpty()) {
            throw new NoSuchMethodException(of.getSimpleName() + " reads or writes no " + type.getSimpleName());
        }
        if (reads.size() > 1 || writes.size() > 1) {
            throw new IllegalStateException("more than one read or write of " + type.getSimpleName() + ": " + reads
                    + " " + writes);
        }
        return new Tie(PUBLIC.unreflect(reads.get(0)).bindTo(format), PUBLIC.unreflect(writes.get(0)).bindTo(format));
    }

    /** A method no tie binds: a static one, a {@code tryRead…} or a check, {@code isValid} or {@code isWritable}. */
    private static boolean quiet(Method method) {
        String name = method.getName();
        return Modifier.isStatic(method.getModifiers()) || name.startsWith("tryRead") || name.equals("isValid")
                || name.equals("isWritable");
    }

    /**
     * The read and the write of a record of the caller's own, found by their signatures alone, whatever their names:
     * the one public {@code (CharSequence, V)} read whose second parameter {@code value} is an instance of, with
     * {@code value} inserted here, and the one public {@code (StringBuilder, parts…)void} write of the record's
     * components, in order, as the value function is handed them. The quiet reads and the checks are left out by name,
     * as {@link #tie} leaves them.
     *
     * @throws NoSuchMethodException where the format has no such read or no such write
     * @throws IllegalStateException where it has more than one of either shape
     */
    static Tie tieRecord(Object format, Class<? extends Record> type, Object value, MethodHandles.Lookup lookup)
            throws ReflectiveOperationException {
        Class<?> of = format.getClass();
        RecordComponent[] components = type.getRecordComponents();
        List<Class<?>> parts = new ArrayList<>(List.of(StringBuilder.class));
        MethodHandle[] accessors = new MethodHandle[components.length];
        int[] reorder = new int[components.length + 1];
        for (int i = 0; i < components.length; i++) {
            parts.add(components[i].getType());
            accessors[i] = lookup.unreflect(components[i].getAccessor());
            reorder[i + 1] = 1;
        }
        List<Method> reads = new ArrayList<>();
        List<Method> writes = new ArrayList<>();
        for (Method method : of.getMethods()) {
            if (quiet(method)) {
                continue;
            }
            Class<?>[] parameters = method.getParameterTypes();
            if (parameters.length == 2 && parameters[0] == CharSequence.class && parameters[1].isInstance(value)
                    && method.getReturnType() != void.class) {
                reads.add(method);
            }
            if (method.getReturnType() == void.class && List.of(parameters).equals(parts)) {
                writes.add(method);
            }
        }
        if (reads.isEmpty() || writes.isEmpty()) {
            throw new NoSuchMethodException(of.getSimpleName() + " reads through no " + value + " or writes no "
                    + parts);
        }
        if (reads.size() > 1 || writes.size() > 1) {
            throw new IllegalStateException("more than one read or write of " + type.getSimpleName() + ": " + reads
                    + " " + writes);
        }
        MethodHandle read = MethodHandles.insertArguments(PUBLIC.unreflect(reads.get(0)).bindTo(format), 1, value)
                .asType(methodType(type, CharSequence.class));
        MethodHandle byParts = PUBLIC.unreflect(writes.get(0)).bindTo(format);
        MethodHandle write = MethodHandles.permuteArguments(MethodHandles.filterArguments(byParts, 1, accessors),
                methodType(void.class, StringBuilder.class, type), reorder);
        return new Tie(read, write);
    }

    // The tie in use.

    private static final BytesType BYTES = new BytesType(Encoding.BASE64, Optional.empty(), Optional.empty(),
            Optional.empty());

    @Test
    void eachHandleIsOfTheExactType() throws ReflectiveOperationException {
        for (Class<?> type : new Class<?>[] {byte[].class, String.class}) {
            Tie tie = tie(configure(BYTES), type);
            assertEquals(methodType(type, CharSequence.class), tie.read().type());
            assertEquals(methodType(void.class, StringBuilder.class, type), tie.write().type());
        }
        assertThrows(NoSuchMethodException.class, () -> tie(configure(BYTES), char[].class),
                "a type the format does not read is refused at configuration");
    }

    /** A refusal of the caller's own, which words its message from the value it is handed. */
    static final class FieldRefused extends RuntimeException {
        FieldRefused(String message) {
            super(message, null, false, false);
        }
    }

    /**
     * The write refusal a caller such as TSON gives its builder: the write is bound as a handle
     * {@code (StringBuilder,T)void}, so the refusal words the message, of the text where it is refused for its form, and
     * of the format, the bound and the count where it is refused for its number of octets.
     */
    static final WriteRefusal WORDED = new WriteRefusal() {
        @Override
        public RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason, int index) {
            return new FieldRefused("a text of " + text.length() + " characters is not " + format.encoding() + ": " + reason
                    + " at " + index);
        }

        @Override
        public RuntimeException length(BytesFormat format, Constraint constraint, long count, long bound) {
            return new FieldRefused(format.encoding() + " of " + count + " octets, and " + constraint + " is " + bound);
        }
    };

    /** A write bound as a handle is refused with a message the refusal words, of the text or of the figures. */
    @Test
    void aWritesRefusalWordsItsMessageFromTheValue() throws Throwable {
        BytesFormat format = BytesFormat.builder().length(32).writeRefusal(WORDED).build();
        Tie sha256 = tie(format, byte[].class);
        Tie text = tie(format, String.class);
        Tie slice = tieRecord(format, Slice.class, (BytesValue<Slice>) Slice::new, MethodHandles.lookup());
        Tie any = tie(BytesFormat.builder().writeRefusal(WORDED).build(), String.class);
        StringBuilder sink = new StringBuilder("x");
        assertEquals("BASE64 of 31 octets, and LENGTH is 32",
                assertThrows(FieldRefused.class, () -> {
                    sha256.write().invokeExact(sink, new byte[31]);
                }).getMessage());
        assertEquals("BASE64 of 3 octets, and LENGTH is 32",
                assertThrows(FieldRefused.class, () -> {
                    slice.write().invokeExact(sink, new Slice(new byte[40], 5, 8));
                }).getMessage());
        assertEquals("BASE64 of 3 octets, and LENGTH is 32",
                assertThrows(FieldRefused.class, () -> {
                    text.write().invokeExact(sink, "TWFu");
                }).getMessage());
        assertEquals("a text of 4 characters is not BASE64: CHARACTER at 2",
                assertThrows(FieldRefused.class, () -> {
                    any.write().invokeExact(sink, "TW$u");
                }).getMessage());
        assertEquals("x", sink.toString(), "a refused write appends nothing");
    }

    /** TSON's digest, {@code sha256 => !bytes ^ { length: 32 }}, and a hex digest of four octets. */
    @Test
    void aBytesFieldReadsAndWritesTheOctets() throws Throwable {
        Tie sha256 = tie(configure(new BytesType(Encoding.BASE64, Optional.of(32L), Optional.empty(),
                Optional.empty())), byte[].class);
        byte[] read = (byte[]) sha256.read().invokeExact((CharSequence) "47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU=");
        assertEquals(32, read.length);
        StringBuilder sink = new StringBuilder();
        sha256.write().invokeExact(sink, read);
        assertEquals("47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU=", sink.toString());
        BytesConstraintException refused = assertThrows(BytesConstraintException.class, () -> {
            byte[] unused = (byte[]) sha256.read().invokeExact((CharSequence) "TWFu");
        });
        assertEquals(BytesConstraintException.Constraint.LENGTH, refused.constraint());
        StringBuilder untouched = new StringBuilder("x");
        assertThrows(BytesConstraintException.class, () -> {
            sha256.write().invokeExact(untouched, new byte[31]);
        });
        assertEquals("x", untouched.toString(), "a refused write appends nothing");

        Tie hex = tie(configure(new BytesType(Encoding.HEX, Optional.of(4L), Optional.empty(), Optional.empty())),
                byte[].class);
        byte[] word = (byte[]) hex.read().invokeExact((CharSequence) "DEADbeef");
        sink.setLength(0);
        hex.write().invokeExact(sink, word);
        assertEquals("deadbeef", sink.toString(), "the octets are the value; base16 is written in lower case");
    }

    /** A {@code String} field keeps the text as given: every option judges it, and its write appends it. */
    @Test
    void aStringFieldIsJudgedByEveryOptionAndKeptAsGiven() throws Throwable {
        Tie text = tie(configure(new BytesType(Encoding.HEX, Optional.empty(), Optional.of(2L), Optional.of(4L))),
                String.class);
        String read = (String) text.read().invokeExact((CharSequence) "DEADbeef");
        assertEquals("DEADbeef", read);
        StringBuilder sink = new StringBuilder();
        text.write().invokeExact(sink, read);
        assertEquals("DEADbeef", sink.toString());
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, () -> {
            text.write().invokeExact(sink, "DEADbeeZ");
        });
        assertEquals(BytesSyntaxException.Reason.CHARACTER, refused.reason());
        assertEquals(7, refused.index());
        assertThrows(BytesConstraintException.class, () -> {
            String unused = (String) text.read().invokeExact((CharSequence) "aa");
        });
        assertEquals("DEADbeef", sink.toString());
    }

    /** A range of an array of the caller's own, and a key that keeps its octets to itself. */
    record Slice(byte[] array, int from, int to) {
    }

    record Key(byte[] octets) {
        Key {
            octets = octets.clone();
        }
    }

    @Test
    void aTypeOfTheCallersOwnIsReadThroughItsValueFunctionAndWrittenByItsParts() throws Throwable {
        BytesFormat format = configure(new BytesType(Encoding.BASE64URL, Optional.empty(), Optional.empty(),
                Optional.of(8L)));
        Tie slice = tieRecord(format, Slice.class, (BytesValue<Slice>) Slice::new, MethodHandles.lookup());
        assertEquals(methodType(Slice.class, CharSequence.class), slice.read().type());
        assertEquals(methodType(void.class, StringBuilder.class, Slice.class), slice.write().type());
        Slice read = (Slice) slice.read().invokeExact((CharSequence) "3q2-7w==");
        assertEquals("deadbeef", HexFormat.of().formatHex(read.array(), read.from(), read.to()));
        StringBuilder sink = new StringBuilder();
        slice.write().invokeExact(sink, new Slice(new byte[] {0, (byte) 0xDE, (byte) 0xAD, 0}, 1, 3));
        assertEquals("3q0=", sink.toString(), "the write is of the range alone");
        assertThrows(BytesConstraintException.class, () -> {
            slice.write().invokeExact(new StringBuilder(), new Slice(new byte[20], 2, 11));
        });

        Tie key = tieRecord(format, Key.class, (BytesValue<Key>) (octets, from, to) -> new Key(Arrays.copyOfRange(
                octets, from, to)), MethodHandles.lookup());
        Key k = (Key) key.read().invokeExact((CharSequence) "3q2-7w==");
        assertArrayEquals(HexFormat.of().parseHex("deadbeef"), k.octets());
        sink.setLength(0);
        key.write().invokeExact(sink, k);
        assertEquals("3q2-7w==", sink.toString(), "a record of one array is written as the host type is");
        assertThrows(NoSuchMethodException.class, () -> tieRecord(format, Slice.class,
                (java.util.function.Function<byte[], Slice>) octets -> null, MethodHandles.lookup()),
                "a value function the format does not take is refused at configuration");
    }
}
