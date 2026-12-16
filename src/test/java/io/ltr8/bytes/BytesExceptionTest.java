package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Every refusal a parse throws is a {@link BytesException}, of the two kinds it permits and no other. */
class BytesExceptionTest {

    private static final int DEFAULT_MAX_LENGTH = 16_777_216;

    @Test
    void theBaseIsSealedOverTheTwoKinds() {
        assertTrue(BytesException.class.isSealed());
        assertArrayEquals(new Class<?>[] {BytesSyntaxException.class, BytesConstraintException.class},
                BytesException.class.getPermittedSubclasses());
        assertEquals(IllegalArgumentException.class, BytesException.class.getSuperclass());
    }

    /** It compiles only while the base permits these two kinds alone: a third would leave the switch incomplete. */
    @Test
    void aSwitchOverTheBaseNeedsNoDefault() {
        assertEquals("syntax LENGTH", kind(assertThrows(BytesException.class, () -> BytesEncoding.BASE64.parse("TWF"))));
        BytesParser<byte[]> two = BytesEncoding.BASE64.parser().length(2).build();
        assertEquals("constraint LENGTH", kind(assertThrows(BytesException.class, () -> two.parse("TWFu"))));
    }

    private static String kind(BytesException refused) {
        return switch (refused) {
            case BytesSyntaxException e -> "syntax " + e.reason();
            case BytesConstraintException e -> "constraint " + e.constraint();
        };
    }

    @Test
    void everySyntaxRefusalIsABytesException() {
        Map<Reason, String> texts = Map.of(Reason.LENGTH, "TWF", Reason.CHARACTER, "TW$u", Reason.PADDING, "T===",
                Reason.TRAILING, "TQ==TWFu", Reason.DECODER, "TWFuTWFuTWFuTWFuTWFuTW$u");
        texts.forEach((reason, text) -> {
            for (Runnable parse : List.<Runnable>of(() -> BytesEncoding.BASE64.parse(text),
                    () -> BytesParser.BASE64.parse(text, 0, text.length()),
                    () -> BytesParser.BASE64.parse(text.getBytes(StandardCharsets.UTF_8), 0, text.length()))) {
                BytesException refused = assertThrows(BytesException.class, parse::run);
                assertInstanceOf(BytesSyntaxException.class, refused, reason::toString);
            }
        });
    }

    @Test
    void everyConstraintRefusalIsABytesExceptionAndCarriesItsLimit() {
        assertLimit(BytesEncoding.BASE64.parser().minLength(4), "TWFu", Constraint.MIN_LENGTH, 3, 4);
        assertLimit(BytesEncoding.BASE64.parser().maxLength(2), "TWFu", Constraint.MAX_LENGTH, 3, 2);
        assertLimit(BytesEncoding.BASE64.parser().length(2), "TWFu", Constraint.LENGTH, 3, 2);
        assertLimit(BytesEncoding.BASE16.parser(), "00".repeat(DEFAULT_MAX_LENGTH + 1), Constraint.MAX_LENGTH,
                DEFAULT_MAX_LENGTH + 1, DEFAULT_MAX_LENGTH);
    }

    /** The exception carries the figures its refusal function is given, so that neither is read from the message. */
    private static void assertLimit(BytesParser.Builder<byte[]> builder, String text, Constraint constraint, int count,
            long limit) {
        BytesException refused = assertThrows(BytesException.class, () -> builder.build().parse(text));
        BytesConstraintException e = assertInstanceOf(BytesConstraintException.class, refused);
        assertEquals(List.of(constraint, count, limit), List.of(e.constraint(), e.count(), e.limit()));
        BytesRefusal<List<Object>> figures = BytesRefusal.of(
                (sequence, from, to, encoding, reason, index) -> List.of(reason),
                (sequence, from, to, broken, counted, option) -> List.of(broken, counted, option));
        assertEquals(List.of(constraint, count, limit),
                builder.reading((octets, from, to) -> List.<Object>of(), figures).build().parse(text));
    }
}
