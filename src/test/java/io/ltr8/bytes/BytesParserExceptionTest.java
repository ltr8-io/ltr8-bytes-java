package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Every refusal a parse throws is a {@link BytesParserException}, of the two kinds it permits and no other. */
class BytesParserExceptionTest {

    private static final int DEFAULT_MAX_LENGTH = 16_777_216;

    @Test
    void theBaseIsSealedOverTheTwoKinds() {
        assertTrue(BytesParserException.class.isSealed());
        assertArrayEquals(new Class<?>[] {BytesSyntaxException.class, BytesConstraintException.class},
                BytesParserException.class.getPermittedSubclasses());
        assertEquals(IllegalArgumentException.class, BytesParserException.class.getSuperclass());
    }

    /** It compiles only while the base permits these two kinds alone: a third would leave the switch incomplete. */
    @Test
    void aSwitchOverTheBaseNeedsNoDefault() {
        assertEquals("syntax LENGTH",
                kind(assertThrows(BytesParserException.class, () -> Formats.of(BytesEncoding.BASE64).readBytes("TWF"))));
        BytesFormat two = Formats.builder(BytesEncoding.BASE64).length(2).build();
        assertEquals("constraint LENGTH", kind(assertThrows(BytesParserException.class, () -> two.readBytes("TWFu"))));
    }

    private static String kind(BytesParserException refused) {
        return switch (refused) {
            case BytesSyntaxException e -> "syntax " + e.reason();
            case BytesConstraintException e -> "constraint " + e.constraint();
        };
    }

    /** Each text is given 64 characters too, so that each path, octets among them, hands it to the JDK. */
    @Test
    void everySyntaxRefusalIsABytesParserException() {
        Map<String, Reason> texts = Map.of("TWF", Reason.LENGTH, "TW$u", Reason.CHARACTER, "T===", Reason.PADDING,
                "TQ==TWFu", Reason.TRAILING, "TWFu".repeat(15) + "TW$u", Reason.CHARACTER,
                "TWFu".repeat(15) + "T===", Reason.PADDING, "TWFu".repeat(14) + "TQ==TWFu", Reason.TRAILING);
        texts.forEach((text, reason) -> {
            for (Runnable parse : List.<Runnable>of(() -> Formats.of(BytesEncoding.BASE64).readBytes(text),
                    () -> Formats.of(BytesEncoding.BASE64).readBytes(text, 0, text.length()),
                    () -> Formats.of(BytesEncoding.BASE64).readBytes(text.getBytes(StandardCharsets.UTF_8), 0,
                    text.length()))) {
                assertEquals("syntax " + reason, kind(assertThrows(BytesParserException.class, parse::run)));
            }
        });
    }

    @Test
    void everyConstraintRefusalIsABytesParserExceptionAndCarriesItsBound() {
        assertBound(Formats.builder(BytesEncoding.BASE64).minLength(4), "TWFu", Constraint.MIN_LENGTH, 3, 4);
        assertBound(Formats.builder(BytesEncoding.BASE64).maxLength(2), "TWFu", Constraint.MAX_LENGTH, 3, 2);
        assertBound(Formats.builder(BytesEncoding.BASE64).length(2), "TWFu", Constraint.LENGTH, 3, 2);
        assertBound(Formats.builder(BytesEncoding.BASE16), "00".repeat(DEFAULT_MAX_LENGTH + 1), Constraint.MAX_LENGTH,
                DEFAULT_MAX_LENGTH + 1, DEFAULT_MAX_LENGTH);
    }

    /** The exception carries the figures its refusal function is given, so that neither is read from the message. */
    private static void assertBound(BytesFormat.Builder builder, String text, Constraint constraint, long count,
            long bound) {
        BytesParserException refused = assertThrows(BytesParserException.class, () -> builder.build().readBytes(text));
        BytesConstraintException e = assertInstanceOf(BytesConstraintException.class, refused);
        assertEquals(List.of(constraint, count, bound), List.of(e.constraint(), e.count(), e.bound()));
        List<Object> handed = new java.util.ArrayList<>();
        ReadRefusal figures = new ReadRefusal() {
            @Override
            public RuntimeException syntax(CharSequence sequence, int from, int to, BytesFormat format,
                    BytesSyntaxException.Reason reason, int index) {
                handed.add(reason);
                return Readings.ANSWERED;
            }

            @Override
            public RuntimeException length(CharSequence sequence, int from, int to, BytesFormat format,
                    Constraint broken, long counted, long option) {
                handed.addAll(List.of(broken, counted, option));
                return Readings.ANSWERED;
            }
        };
        assertThrows(RuntimeException.class, () -> builder.readRefusal(figures).build().readBytes(text));
        assertEquals(List.of(constraint, count, bound), handed);
    }
}
