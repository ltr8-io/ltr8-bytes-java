package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesFormat.WriteRefusal;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The surface of a {@link BytesFormat}: exactly the reads, writes and accessors settled, each read named by the one
 * rule, {@code read} and what it answers, and its refusals two interfaces whose every method is required.
 */
class FormatSurfaceTest {

    @Test
    void theFormatHasExactlyTheSettledMembers() {
        assertEquals(Set.of("field STANDARD", "builder()",
                "readBytes(CharSequence)", "readBytes(CharSequence,int,int)", "readBytes(byte[],int,int)",
                "readValue(CharSequence,BytesValue)", "readValue(CharSequence,int,int,BytesValue)",
                "readValue(byte[],int,int,BytesValue)",
                "readString(CharSequence)", "readString(CharSequence,int,int)", "readString(byte[],int,int)",
                "read(byte[],int,CharSequence)", "read(byte[],int,CharSequence,int,int)",
                "read(byte[],int,byte[],int,int)",
                "tryReadBytes(CharSequence)", "tryReadBytes(CharSequence,int,int)", "tryReadBytes(byte[],int,int)",
                "tryReadValue(CharSequence,BytesValue)", "tryReadValue(CharSequence,int,int,BytesValue)",
                "tryReadValue(byte[],int,int,BytesValue)",
                "tryReadString(CharSequence)", "tryReadString(CharSequence,int,int)", "tryReadString(byte[],int,int)",
                "tryRead(byte[],int,CharSequence)", "tryRead(byte[],int,CharSequence,int,int)",
                "tryRead(byte[],int,byte[],int,int)",
                "isValid(CharSequence)", "isValid(CharSequence,int,int)", "isValid(byte[],int,int)",
                "count(CharSequence,int,int)", "count(byte[],int,int)",
                "isWritable(CharSequence)", "isWritable(byte[])", "isWritable(byte[],int,int)",
                "write(StringBuilder,byte[])", "write(StringBuilder,byte[],int,int)", "write(StringBuilder,String)",
                "write(byte[],int,byte[],int,int)",
                "encoding()", "length()", "minLength()", "maxLength()", "maxLengthCeiling()", "allowMissingPadding()"),
                PublicSurfaceTest.publicMembers(BytesFormat.class));
        assertEquals(Set.of("encoding(BytesEncoding)", "length(long)", "minLength(long)", "maxLength(long)",
                "allowMissingPadding(boolean)", "readRefusal(ReadRefusal)", "writeRefusal(WriteRefusal)", "build()"),
                PublicSurfaceTest.publicMembers(BytesFormat.Builder.class));
    }

    /** A refusal answers the exception to throw, and has no default: one would throw for a text past the bound. */
    @Test
    void eachRefusalAnswersAnExceptionAndRequiresEveryMethod() {
        assertEquals(Set.of("syntax(CharSequence,int,int,BytesFormat,Reason,int)",
                "length(CharSequence,int,int,BytesFormat,Constraint,long,long)", "throwing()"),
                PublicSurfaceTest.publicMembers(ReadRefusal.class));
        assertEquals(Set.of("syntax(CharSequence,BytesFormat,Reason,int)", "length(BytesFormat,Constraint,long,long)",
                "throwing()"), PublicSurfaceTest.publicMembers(WriteRefusal.class));
        for (Class<?> refusal : List.of(ReadRefusal.class, WriteRefusal.class)) {
            assertFalse(refusal.isAnnotationPresent(FunctionalInterface.class), refusal::toString);
            for (Method method : refusal.getMethods()) {
                assertFalse(method.isDefault(), method::toString);
                if (!Modifier.isStatic(method.getModifiers())) {
                    assertEquals(RuntimeException.class, method.getReturnType(), method::toString);
                }
            }
        }
    }

    /**
     * One read and one write of each host type in the plain shapes a caller binds by signature:
     * {@code (CharSequence)T}, {@code (CharSequence,int,int)T} and {@code (StringBuilder,T)void}, and no second method
     * of any of those shapes for one type.
     */
    @Test
    void eachHostTypeHasOneReadAndOneWriteInThePlainShapes() {
        for (Class<?> type : List.of(byte[].class, String.class)) {
            List<Method> whole = new java.util.ArrayList<>();
            List<Method> ranged = new java.util.ArrayList<>();
            List<Method> written = new java.util.ArrayList<>();
            for (Method method : BytesFormat.class.getMethods()) {
                List<Class<?>> parameters = Arrays.asList(method.getParameterTypes());
                if (method.getReturnType() == type && parameters.equals(List.of(CharSequence.class))) {
                    whole.add(method);
                }
                if (method.getReturnType() == type
                        && parameters.equals(List.of(CharSequence.class, int.class, int.class))) {
                    ranged.add(method);
                }
                if (method.getReturnType() == void.class && parameters.equals(List.of(StringBuilder.class, type))) {
                    written.add(method);
                }
            }
            assertEquals(1, whole.size(), () -> type + " (CharSequence): " + whole);
            assertEquals(1, ranged.size(), () -> type + " (CharSequence,int,int): " + ranged);
            assertEquals(1, written.size(), () -> type + " (StringBuilder,T): " + written);
        }
    }

    /** The value function is given at the read, and the refusals at the builder alone. */
    @Test
    void theValueIsTheReadsAndTheRefusalsTheBuilders() {
        for (Method method : BytesFormat.class.getMethods()) {
            List<Class<?>> parameters = Arrays.asList(method.getParameterTypes());
            assertFalse(parameters.contains(ReadRefusal.class) || parameters.contains(WriteRefusal.class),
                    method::toString);
            if (parameters.contains(BytesValue.class)) {
                assertTrue(method.getName().equals("readValue") || method.getName().equals("tryReadValue"),
                        method::toString);
                assertEquals(BytesValue.class, parameters.get(parameters.size() - 1), "the value function is last");
            }
        }
    }

    @Test
    void theFormatIsFinalAndMadeByItsBuilderAlone() {
        for (Class<?> type : List.of(BytesFormat.class, BytesFormat.Builder.class)) {
            assertTrue(Modifier.isFinal(type.getModifiers()), type::toString);
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                assertTrue(Modifier.isPrivate(constructor.getModifiers()), constructor::toString);
            }
        }
    }
}
