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

/** A {@link BytesParser}'s options: what each admits and refuses, the order they are judged in, and the builder. */
class ConfigurableParserTest {

    static BytesParser<byte[]> readyMade(BytesEncoding encoding) {
        return switch (encoding) {
            case BASE64 -> BytesParser.BASE64;
            case BASE64URL -> BytesParser.BASE64URL;
            case BASE32 -> BytesParser.BASE32;
            case BASE16 -> BytesParser.BASE16;
        };
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void theReadyMadeParserIsItsEncodingWithNoOptionSet(BytesEncoding encoding) {
        BytesParser<byte[]> parser = readyMade(encoding);
        assertSame(encoding, parser.encoding());
        assertEquals(OptionalLong.empty(), parser.length());
        assertEquals(OptionalLong.empty(), parser.minLength());
        assertEquals(OptionalLong.of(16_777_216), parser.maxLength());
        Random random = new Random(encoding.ordinal());
        for (int n = 0; n < 2_000; n++) {
            String text = EquivalenceTest.randomText(random, encoding.quantum * random.nextInt(4),
                    EquivalenceTest.alphabetOf(encoding) + "=$");
            Optional<byte[]> read = encoding.tryParse(text);
            assertEquals(read.isPresent(), parser.isValid(text), text);
            read.ifPresent(octets -> assertArrayEquals(octets, parser.parse(text), text));
            if (read.isEmpty()) {
                assertEquals(assertThrows(BytesSyntaxException.class, () -> encoding.parse(text)).getMessage(),
                        assertThrows(BytesSyntaxException.class, () -> parser.parse(text)).getMessage());
            }
        }
    }

    @Test
    void eachOptionAdmitsItsCountsAndRefusesTheRest() {
        BytesParser<byte[]> exact = BytesEncoding.BASE16.parser().length(2).build();
        BytesParser<byte[]> atLeast = BytesEncoding.BASE16.parser().minLength(2).build();
        BytesParser<byte[]> atMost = BytesEncoding.BASE16.parser().maxLength(2).build();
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
        judged(BytesEncoding.BASE64.parser().length(0).build(), "", null, 0);
        judged(BytesEncoding.BASE64.parser().length(0).build(), "TQ==", Constraint.LENGTH, 1);
        judged(BytesEncoding.BASE64.parser().maxLength(0).build(), "TQ==", Constraint.MAX_LENGTH, 1);
        judged(BytesEncoding.BASE64.parser().minLength(0).build(), "", null, 0);
    }

    @Test
    void anOptionIsOf128MebibytesAtMost() {
        int most = 134_217_728;
        judged(BytesEncoding.BASE64.parser().maxLength(most).build(), "TWFu", null, 3);
        judged(BytesEncoding.BASE64.parser().minLength(most).maxLength(most).build(), "TWFu", Constraint.MIN_LENGTH, 3);
        judged(BytesEncoding.BASE64.parser().length(most).build(), "TWFu", Constraint.LENGTH, 3);
        for (long more : new long[] {most + 1L, 1L << 32, Long.MAX_VALUE}) {
            String words = " is " + more + ", and it is 134217728 at most";
            refusedNaming(BytesEncoding.BASE64.parser().maxLength(more), "maxLength" + words);
            refusedNaming(BytesEncoding.BASE64.parser().minLength(more), "minLength" + words);
            refusedNaming(BytesEncoding.BASE64.parser().length(more), "length" + words);
        }
    }

    /** An exact length chooses one size, so it has no default maximum beside it; a minimum does not, and has. */
    @Test
    void theDefaultMaximumStandsUnlessItOrALengthIsSet() {
        int most = 16_777_216;
        assertEquals(OptionalLong.of(most), BytesEncoding.BASE16.parser().minLength(most).build().maxLength());
        refusedNaming(BytesEncoding.BASE16.parser().minLength(most + 1),
                "minLength 16777217 is above maxLength 16777216");
        assertEquals(OptionalLong.empty(), BytesEncoding.BASE16.parser().length(most + 1).build().maxLength());
        assertEquals(OptionalLong.empty(), BytesEncoding.BASE16.parser().length(1).build().maxLength());
        assertEquals(OptionalLong.empty(),
                BytesEncoding.BASE16.parser().minLength(most + 1).length(most + 2).build().maxLength());
        assertEquals(OptionalLong.of(9), BytesEncoding.BASE16.parser().length(1).maxLength(9).build().maxLength());
    }

    /** The bounds are judged before the exact length, so a count outside both is refused by the bound. */
    @Test
    void theBoundsAreJudgedBeforeTheExactLength() {
        BytesParser<byte[]> all = BytesEncoding.BASE16.parser().minLength(2).maxLength(4).length(3).build();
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
                for (int limit = 0; limit < 14; limit++) {
                    int held = limit;
                    BytesParser<byte[]> exact = m.encoding.parser().length(limit).build();
                    if (limit == m.count) {
                        assertEquals(m.reason,
                                assertThrows(BytesSyntaxException.class, () -> exact.parse(text), m.text).reason());
                    } else {
                        BytesConstraintException refused = assertThrows(BytesConstraintException.class,
                                () -> exact.parse(text), m.text + " at " + held);
                        assertEquals(Constraint.LENGTH, refused.constraint());
                        assertEquals(m.count, refused.count(), m.text);
                    }
                    assertFalse(exact.isValid(text), m.text);
                    assertTrue(exact.tryParse(text).isEmpty(), m.text);
                    BytesParser<byte[]> most = m.encoding.parser().maxLength(limit).build();
                    assertThrows(refusal(limit < m.count),
                            () -> most.parse(text), m.text);
                    BytesParser<byte[]> least = m.encoding.parser().minLength(limit).build();
                    assertThrows(refusal(limit > m.count),
                            () -> least.parse(text), m.text);
                }
            }
        }
    }

    @Test
    void aRefusalCarriesTheCountAndSaysWhatRefusedIt() {
        BytesConstraintException refused = assertThrows(BytesConstraintException.class,
                () -> BytesEncoding.BASE32.parser().minLength(2).build().parse("MY======"));
        assertEquals(Constraint.MIN_LENGTH, refused.constraint());
        assertEquals(1, refused.count());
        assertEquals("1 octets by the text's code points are fewer than minLength 2", refused.getMessage());
        assertEquals("5 octets by the text's code points are more than maxLength 4",
                assertThrows(BytesConstraintException.class,
                        () -> BytesEncoding.BASE16.parser().maxLength(4).build().parse("aabbccddee")).getMessage());
        assertEquals("3 octets by the text's code points are not length 32", assertThrows(BytesConstraintException.class,
                () -> BytesEncoding.BASE64.parser().length(32).build().parse("TWFu")).getMessage());
    }

    @Test
    void aRangeIsJudgedByTheOctetsItHolds() {
        BytesParser<byte[]> two = BytesEncoding.BASE16.parser().length(2).build();
        String buffer = "zzaabbzz";
        assertArrayEquals(new byte[] {(byte) 0xAA, (byte) 0xBB}, two.parse(buffer, 2, 6));
        assertTrue(two.isValid(buffer, 2, 6));
        assertTrue(two.tryParse(buffer, 2, 6).isPresent());
        assertFalse(two.isValid(buffer, 2, 4));
        assertEquals(Constraint.LENGTH,
                assertThrows(BytesConstraintException.class, () -> two.parse(buffer, 2, 4)).constraint());
        assertEquals(0, assertThrows(BytesSyntaxException.class, () -> two.parse(buffer, 0, 4)).index());
    }

    @Test
    void violationJudgesAnArraysLength() {
        BytesParser<byte[]> all = BytesEncoding.BASE64.parser().minLength(2).maxLength(4).length(3).build();
        assertEquals(Optional.of(Constraint.MIN_LENGTH), all.violation(new byte[1]));
        assertEquals(Optional.of(Constraint.LENGTH), all.violation(new byte[2]));
        assertEquals(Optional.empty(), all.violation(new byte[3]));
        assertEquals(Optional.of(Constraint.MAX_LENGTH), all.violation(new byte[5]));
        assertEquals(Optional.empty(), BytesParser.BASE16.violation(new byte[0]));
        assertEquals("octets", assertThrows(NullPointerException.class, () -> all.violation(null)).getMessage());
    }

    /** {@link BytesParser#tryParse} and {@link BytesParser#isValid} agree with {@link BytesParser#parse} everywhere. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void theFormsThatDoNotThrowAgreeWithParse(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 100);
        for (int n = 0; n < 300; n++) {
            BytesParser.Builder<byte[]> builder = encoding.parser();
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
            BytesParser<byte[]> parser = builder.build();
            for (int t = 0; t < 30; t++) {
                String text = EquivalenceTest.randomText(random, random.nextInt(4) == 0 ? random.nextInt(20)
                        : encoding.quantum * random.nextInt(5), EquivalenceTest.alphabetOf(encoding) + "==$");
                byte[] parsed;
                try {
                    parsed = parser.parse(text);
                } catch (BytesSyntaxException | BytesConstraintException e) {
                    parsed = null;
                }
                Optional<byte[]> tried = parser.tryParse(text);
                assertEquals(parsed != null, parser.isValid(text), text);
                assertEquals(parsed != null, tried.isPresent(), text);
                if (parsed != null) {
                    assertArrayEquals(parsed, tried.get(), text);
                    assertEquals(Optional.empty(), parser.violation(parsed));
                }
            }
        }
    }

    @Test
    void theBuilderRefusesOptionsThatAdmitNothingNamingThem() {
        refusedNaming(BytesEncoding.BASE64.parser().minLength(-1), "minLength");
        refusedNaming(BytesEncoding.BASE64.parser().maxLength(-1), "maxLength");
        refusedNaming(BytesEncoding.BASE64.parser().length(-1), "length");
        refusedNaming(BytesEncoding.BASE64.parser().minLength(3).maxLength(2), "minLength 3 is above maxLength 2");
        refusedNaming(BytesEncoding.BASE64.parser().minLength(3).length(2), "length 2 is below minLength 3");
        refusedNaming(BytesEncoding.BASE64.parser().maxLength(3).length(4), "length 4 is above maxLength 3");
    }

    @Test
    void anOptionGivenTwiceIsTheSecond() {
        BytesParser<byte[]> parser = BytesEncoding.BASE32.parser().length(1).length(2).minLength(5).minLength(1)
                .maxLength(1).maxLength(9).build();
        assertEquals(OptionalLong.of(2), parser.length());
        assertEquals(OptionalLong.of(1), parser.minLength());
        assertEquals(OptionalLong.of(9), parser.maxLength());
        assertSame(BytesEncoding.BASE32, parser.encoding());
    }

    @Test
    void aBuilderMakesIndependentParsers() {
        BytesParser.Builder<byte[]> builder = BytesEncoding.BASE16.parser().length(1);
        BytesParser<byte[]> one = builder.build();
        BytesParser<byte[]> two = builder.length(2).build();
        assertEquals(OptionalLong.of(1), one.length());
        assertEquals(OptionalLong.of(2), two.length());
    }

    private static void judged(BytesParser<byte[]> parser, String text, Constraint expected, int count) {
        if (expected == null) {
            assertEquals(count, parser.parse(text).length, text);
            assertTrue(parser.isValid(text), text);
            assertTrue(parser.tryParse(text).isPresent(), text);
            return;
        }
        BytesConstraintException refused = assertThrows(BytesConstraintException.class, () -> parser.parse(text));
        assertEquals(expected, refused.constraint(), text);
        assertEquals(count, refused.count(), text);
        assertFalse(parser.isValid(text), text);
        assertTrue(parser.tryParse(text).isEmpty(), text);
        assertEquals(Optional.of(expected), parser.violation(new byte[count]), text);
    }

    private static Class<? extends IllegalArgumentException> refusal(boolean byAnOption) {
        return byAnOption ? BytesConstraintException.class : BytesSyntaxException.class;
    }

    private static void refusedNaming(BytesParser.Builder<byte[]> builder, String words) {
        String message = assertThrows(IllegalArgumentException.class, builder::build).getMessage();
        assertTrue(message.startsWith(words), message);
    }
}
