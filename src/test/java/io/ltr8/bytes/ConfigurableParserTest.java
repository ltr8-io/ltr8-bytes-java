package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** A {@link BytesFormat}'s options: what each admits and refuses, the order they are judged in, and the builder. */
class ConfigurableParserTest {

    static BytesFormat readyMade(BytesEncoding encoding) {
        return Formats.of(encoding);
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void theReadyMadeParserIsItsEncodingWithNoOptionSet(BytesEncoding encoding) {
        BytesFormat parser = readyMade(encoding);
        assertSame(encoding, parser.encoding());
        assertEquals(OptionalLong.empty(), parser.length());
        assertEquals(0, parser.minLength());
        assertEquals(16_777_216, parser.maxLength(), "the default bound");
        Random random = new Random(encoding.ordinal());
        for (int n = 0; n < 2_000; n++) {
            String text = EquivalenceTest.randomText(random, encoding.quantum * random.nextInt(4),
                    EquivalenceTest.alphabetOf(encoding) + "=$");
            Optional<byte[]> read = Formats.of(encoding).tryReadBytes(text);
            assertEquals(read.isPresent(), parser.isValid(text), text);
            read.ifPresent(octets -> assertArrayEquals(octets, parser.readBytes(text), text));
            if (read.isEmpty()) {
                assertEquals(assertThrows(BytesSyntaxException.class,
                        () -> Formats.of(encoding).readBytes(text)).getMessage(),
                        assertThrows(BytesSyntaxException.class, () -> parser.readBytes(text)).getMessage());
            }
        }
    }

    @Test
    void eachOptionAdmitsItsCountsAndRefusesTheRest() {
        BytesFormat exact = Formats.builder(BytesEncoding.BASE16).length(2).build();
        BytesFormat atLeast = Formats.builder(BytesEncoding.BASE16).minLength(2).build();
        BytesFormat atMost = Formats.builder(BytesEncoding.BASE16).maxLength(2).build();
        List<String> texts = List.of("", "aa", "aabb", "aabbcc");
        for (int count = 0; count < texts.size(); count++) {
            String text = texts.get(count);
            judged(exact, text, count == 2 ? null : Constraint.LENGTH, count);
            judged(atLeast, text, count >= 2 ? null : Constraint.MIN_LENGTH, count);
            judged(atMost, text, count <= 2 ? null : Constraint.MAX_LENGTH, count);
        }
    }

    @Test
    void zeroIsAnOption() {
        judged(Formats.builder(BytesEncoding.BASE64).length(0).build(), "", null, 0);
        judged(Formats.builder(BytesEncoding.BASE64).length(0).build(), "TQ==", Constraint.LENGTH, 1);
        judged(Formats.builder(BytesEncoding.BASE64).maxLength(0).build(), "TQ==", Constraint.MAX_LENGTH, 1);
        judged(Formats.builder(BytesEncoding.BASE64).minLength(0).build(), "", null, 0);
    }

    @Test
    void anOptionIsOf128MebibytesAtMost() {
        int most = 134_217_728;
        judged(Formats.builder(BytesEncoding.BASE64).maxLength(most).build(), "TWFu", null, 3);
        judged(Formats.builder(BytesEncoding.BASE64).minLength(most).maxLength(most).build(), "TWFu", Constraint.MIN_LENGTH,
                3);
        judged(Formats.builder(BytesEncoding.BASE64).length(most).build(), "TWFu", Constraint.LENGTH, 3);
        for (long more : new long[] {most + 1L, 1L << 32, Long.MAX_VALUE}) {
            String words = " is " + more + ", and it is 134217728 at most";
            refusedNaming(Formats.builder(BytesEncoding.BASE64).maxLength(more), "maxLength" + words);
            refusedNaming(Formats.builder(BytesEncoding.BASE64).minLength(more), "minLength" + words);
            refusedNaming(Formats.builder(BytesEncoding.BASE64).length(more), "length" + words);
        }
    }

    /** An exact length chooses one size, so it has no default maximum beside it; a minimum does not, and has. */
    @Test
    void theDefaultMaximumStandsUnlessItOrALengthIsSet() {
        int most = 16_777_216;
        BytesFormat least = Formats.builder(BytesEncoding.BASE16).minLength(most).build();
        assertEquals(most, least.maxLength(), "the default bound");
        assertEquals(Optional.of(Constraint.MAX_LENGTH), Formats.refusedFor(least, new byte[most + 1]));
        refusedNaming(Formats.builder(BytesEncoding.BASE16).minLength(most + 1),
                "minLength 16777217 is above maxLength 16777216");
        // Where an exact length is set, the maximum has no default: it is the greatest any option admits.
        long greatest = 8L * most;
        BytesFormat beyond = Formats.builder(BytesEncoding.BASE16).length(most + 1).build();
        assertEquals(List.of(0L, greatest), List.of(beyond.minLength(), beyond.maxLength()));
        assertEquals(greatest, Formats.builder(BytesEncoding.BASE16).length(1).build().maxLength());
        BytesFormat both = Formats.builder(BytesEncoding.BASE16).minLength(most + 1).length(most + 2).build();
        assertEquals(List.of(most + 1L, greatest), List.of(both.minLength(), both.maxLength()));
        assertEquals(9, Formats.builder(BytesEncoding.BASE16).length(1).maxLength(9).build().maxLength());
    }

    /** The bounds are judged before the exact length, so a count outside both is refused by the bound. */
    @Test
    void theBoundsAreJudgedBeforeTheExactLength() {
        BytesFormat all = Formats.builder(BytesEncoding.BASE16).minLength(2).maxLength(4).length(3).build();
        judged(all, "aa", Constraint.MIN_LENGTH, 1);
        judged(all, "aabbccddee", Constraint.MAX_LENGTH, 5);
        judged(all, "aabb", Constraint.LENGTH, 2);
        judged(all, "aabbccdd", Constraint.LENGTH, 4);
        judged(all, "aabbcc", null, 3);
        assertEquals(List.of(Constraint.MIN_LENGTH, Constraint.MAX_LENGTH, Constraint.LENGTH),
                List.of(Constraint.values()));
    }

    /** A text whose count an option refuses is refused for that, whatever its form, and one admitted for its form. */
    @Test
    void theCountIsJudgedBeforeTheText() {
        record Malformed(BytesEncoding encoding, String text, int count, BytesSyntaxException.Reason reason) {
        }
        List<Malformed> texts = List.of(
                new Malformed(BytesEncoding.BASE64, "TW$=", 2, BytesSyntaxException.Reason.CHARACTER),
                new Malformed(BytesEncoding.BASE64, "TQ==TWFu", 6, BytesSyntaxException.Reason.TRAILING),
                new Malformed(BytesEncoding.BASE64, "TWFuT", 3, BytesSyntaxException.Reason.LENGTH),
                new Malformed(BytesEncoding.BASE64, "====", 1, BytesSyntaxException.Reason.PADDING),
                new Malformed(BytesEncoding.BASE64URL, "éé", 1, BytesSyntaxException.Reason.LENGTH),
                new Malformed(BytesEncoding.BASE64, "AAAé", 3, BytesSyntaxException.Reason.CHARACTER),
                new Malformed(BytesEncoding.BASE64, "中中中中", 3, BytesSyntaxException.Reason.CHARACTER),
                new Malformed(BytesEncoding.BASE64, "😀😀😀😀", 3, BytesSyntaxException.Reason.CHARACTER),
                new Malformed(BytesEncoding.BASE64, "\uD83D\uD83D\uDE00\uDE00A", 3, BytesSyntaxException.Reason.CHARACTER),
                new Malformed(BytesEncoding.BASE32, "MZXW6Y==", 3, BytesSyntaxException.Reason.PADDING),
                new Malformed(BytesEncoding.BASE32, "A======", 0, BytesSyntaxException.Reason.LENGTH),
                new Malformed(BytesEncoding.BASE32, "A=======", 1, BytesSyntaxException.Reason.PADDING),
                new Malformed(BytesEncoding.BASE16, "ab==", 2, BytesSyntaxException.Reason.CHARACTER));
        for (Malformed m : texts) {
            for (CharSequence text : new CharSequence[] {m.text, new StringBuilder(m.text)}) {
                for (int bound = 0; bound < 14; bound++) {
                    int held = bound;
                    BytesFormat exact = Formats.builder(m.encoding).length(bound).build();
                    if (bound == m.count) {
                        assertEquals(m.reason,
                                assertThrows(BytesSyntaxException.class, () -> exact.readBytes(text), m.text).reason());
                    } else {
                        BytesConstraintException refused = assertThrows(BytesConstraintException.class,
                                () -> exact.readBytes(text), m.text + " at " + held);
                        assertEquals(Constraint.LENGTH, refused.constraint());
                        assertEquals(m.count, refused.count(), m.text);
                    }
                    assertFalse(exact.isValid(text), m.text);
                    assertTrue(exact.tryReadBytes(text).isEmpty(), m.text);
                    BytesFormat most = Formats.builder(m.encoding).maxLength(bound).build();
                    assertThrows(refusal(bound < m.count),
                            () -> most.readBytes(text), m.text);
                    BytesFormat least = Formats.builder(m.encoding).minLength(bound).build();
                    assertThrows(refusal(bound > m.count),
                            () -> least.readBytes(text), m.text);
                }
            }
        }
    }

    @Test
    void aRefusalCarriesTheCountAndSaysWhatRefusedIt() {
        BytesConstraintException refused = assertThrows(BytesConstraintException.class,
                () -> Formats.builder(BytesEncoding.BASE32).minLength(2).build().readBytes("MY======"));
        assertEquals(Constraint.MIN_LENGTH, refused.constraint());
        assertEquals(1, refused.count());
        assertEquals("1 octets by the text's code points are fewer than minLength 2", refused.getMessage());
        assertEquals("5 octets by the text's code points are more than maxLength 4",
                assertThrows(BytesConstraintException.class,
                        () -> Formats.builder(BytesEncoding.BASE16).maxLength(4).build()
                                .readBytes("aabbccddee")).getMessage());
        assertEquals("3 octets by the text's code points are not length 32", assertThrows(BytesConstraintException.class,
                () -> Formats.builder(BytesEncoding.BASE64).length(32).build().readBytes("TWFu")).getMessage());
    }

    @Test
    void aRangeIsJudgedByTheOctetsItHolds() {
        BytesFormat two = Formats.builder(BytesEncoding.BASE16).length(2).build();
        String buffer = "zzaabbzz";
        assertArrayEquals(new byte[] {(byte) 0xAA, (byte) 0xBB}, two.readBytes(buffer, 2, 6));
        assertTrue(two.isValid(buffer, 2, 6));
        assertTrue(two.tryReadBytes(buffer, 2, 6).isPresent());
        assertFalse(two.isValid(buffer, 2, 4));
        assertEquals(Constraint.LENGTH,
                assertThrows(BytesConstraintException.class, () -> two.readBytes(buffer, 2, 4)).constraint());
        assertEquals(0, assertThrows(BytesSyntaxException.class, () -> two.readBytes(buffer, 0, 4)).index());
    }

    @Test
    void isWritableJudgesAnArraysLength() {
        BytesFormat all = Formats.builder(BytesEncoding.BASE64).minLength(2).maxLength(4).length(3).build();
        assertEquals(Optional.of(Constraint.MIN_LENGTH), Formats.refusedFor(all, new byte[1]));
        assertEquals(Optional.of(Constraint.LENGTH), Formats.refusedFor(all, new byte[2]));
        assertEquals(Optional.empty(), Formats.refusedFor(all, new byte[3]));
        assertEquals(Optional.of(Constraint.MAX_LENGTH), Formats.refusedFor(all, new byte[5]));
        assertEquals(Optional.empty(), Formats.refusedFor(Formats.of(BytesEncoding.BASE16), new byte[0]));
        assertEquals("octets", assertThrows(NullPointerException.class, () -> all.isWritable((byte[]) null))
                .getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> all.isWritable((CharSequence) null))
                .getMessage());
    }

    /** {@code tryReadBytes} and {@code isValid} agree with {@code readBytes} everywhere. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void theFormsThatDoNotThrowAgreeWithParse(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 100);
        for (int n = 0; n < 300; n++) {
            BytesFormat.Builder builder = Formats.builder(encoding);
            int min = random.nextInt(6);
            int max = min + random.nextInt(6);
            if (random.nextBoolean()) {
                builder.minLength(min);
            }
            if (random.nextBoolean()) {
                builder.maxLength(max);
            }
            if (random.nextInt(3) == 0) {
                builder.length(min + random.nextInt(max - min + 1));
            }
            BytesFormat parser = builder.build();
            for (int t = 0; t < 30; t++) {
                String text = EquivalenceTest.randomText(random, random.nextInt(4) == 0 ? random.nextInt(20)
                        : encoding.quantum * random.nextInt(5), EquivalenceTest.alphabetOf(encoding) + "==$");
                byte[] parsed;
                try {
                    parsed = parser.readBytes(text);
                } catch (BytesSyntaxException | BytesConstraintException e) {
                    parsed = null;
                }
                Optional<byte[]> tried = parser.tryReadBytes(text);
                assertEquals(parsed != null, parser.isValid(text), text);
                assertEquals(parsed != null, tried.isPresent(), text);
                if (parsed != null) {
                    assertArrayEquals(parsed, tried.get(), text);
                    assertEquals(Optional.empty(), Formats.refusedFor(parser, parsed));
                }
            }
        }
    }

    @Test
    void theBuilderRefusesOptionsThatAdmitNothingNamingThem() {
        refusedNaming(Formats.builder(BytesEncoding.BASE64).minLength(-1), "minLength");
        refusedNaming(Formats.builder(BytesEncoding.BASE64).maxLength(-1), "maxLength");
        refusedNaming(Formats.builder(BytesEncoding.BASE64).length(-1), "length");
        refusedNaming(Formats.builder(BytesEncoding.BASE64).minLength(3).maxLength(2), "minLength 3 is above maxLength 2");
        refusedNaming(Formats.builder(BytesEncoding.BASE64).minLength(3).length(2), "length 2 is below minLength 3");
        refusedNaming(Formats.builder(BytesEncoding.BASE64).maxLength(3).length(4), "length 4 is above maxLength 3");
    }

    @Test
    void anOptionGivenTwiceIsTheSecond() {
        BytesFormat parser = Formats.builder(BytesEncoding.BASE32).minLength(5).minLength(1).maxLength(1).maxLength(9)
                .build();
        assertEquals(1, parser.minLength());
        assertEquals(9, parser.maxLength());
        assertSame(BytesEncoding.BASE32, parser.encoding());
        assertEquals(OptionalLong.of(2), Formats.builder(BytesEncoding.BASE32).length(1).length(2).build().length());
    }

    @Test
    void aBuilderMakesIndependentParsers() {
        BytesFormat.Builder builder = Formats.builder(BytesEncoding.BASE16).length(1);
        BytesFormat one = builder.build();
        BytesFormat two = builder.length(2).build();
        assertEquals(OptionalLong.of(1), one.length());
        assertEquals(OptionalLong.of(2), two.length());
    }

    private static void judged(BytesFormat parser, String text, Constraint expected, int count) {
        if (expected == null) {
            assertEquals(count, parser.readBytes(text).length, text);
            assertTrue(parser.isValid(text), text);
            assertTrue(parser.tryReadBytes(text).isPresent(), text);
            return;
        }
        BytesConstraintException refused = assertThrows(BytesConstraintException.class, () -> parser.readBytes(text));
        assertEquals(expected, refused.constraint(), text);
        assertEquals(count, refused.count(), text);
        assertFalse(parser.isValid(text), text);
        assertTrue(parser.tryReadBytes(text).isEmpty(), text);
        assertEquals(Optional.of(expected), Formats.refusedFor(parser, new byte[count]), text);
    }

    private static Class<? extends IllegalArgumentException> refusal(boolean byAnOption) {
        return byAnOption ? BytesConstraintException.class : BytesSyntaxException.class;
    }

    private static void refusedNaming(BytesFormat.Builder builder, String words) {
        String message = assertThrows(IllegalArgumentException.class, builder::build).getMessage();
        assertTrue(message.startsWith(words), message);
    }
}
