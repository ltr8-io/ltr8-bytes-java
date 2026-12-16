package io.ltr8.bytes;

import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.unicode.units.CodePoints;
import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Counts;
import io.ltr8.vectors.HubSuite.Format;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The hub's conformance suite, which {@link HubSuite} reads, every case judged through each entry point of
 * {@link BytesEncoding} and {@link BytesParser}: whole and over a range, as a {@code String}, which base64 of 24
 * characters or more hands to {@code java.util.Base64}, and as a {@code CharBuffer}, which the library always scans;
 * through the caller's refusal function; and as the octets of its UTF-8, for every text that has one, which one that
 * holds a lone surrogate has not. Octets, a text's or a case's own, are an array of nothing else and a range of a larger
 * one: past the end of the first a read raises, and past the end of the second it finds what is no part of the text.
 */
class HubVectorsTest {

    private static final Set<String> LENGTHS = Set.of("length", "min_length", "max_length");
    private static final Map<String, Format> FORMATS = Map.of(
            "base64", format("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
            "base64url", format("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
            "base32", format("LENGTH", "CHARACTER", "PADDING"),
            "base16", format("LENGTH", "CHARACTER"));

    private static final long DEFAULT_MAX_LENGTH = 16_777_216;

    // Text about a range, so that a refusal's index is seen to count from the start of the caller's buffer.
    private static final String BEFORE = "xyz";
    private static final String AFTER = "TWFu";

    private static Format format(String... reasons) {
        Map<String, Boolean> indexed = new HashMap<>();
        for (String reason : reasons) {
            indexed.put(reason, !reason.equals("LENGTH"));
        }
        return new Format(LENGTHS, indexed, LENGTHS);
    }

    /** What the suite at {@code SUITE_PIN} comes to: the cases asked, and none skipped. It changes with the pin. */
    private static final Counts COUNTS = new Counts(3927, Map.of());

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        return HubSuite.tests("ltr8-bytes", FORMATS, Set.of(), COUNTS, HubVectorsTest::judge);
    }

    private static List<String> judge(Case c) {
        BytesEncoding encoding = BytesEncoding.valueOf(c.format().toUpperCase(Locale.ROOT));
        BytesParser.Builder<byte[]> builder = encoding.parser();
        if (c.option("length") != null) {
            builder.length(HubSuite.longValue(c.option("length")));
        }
        if (c.option("min_length") != null) {
            builder.minLength(HubSuite.longValue(c.option("min_length")));
        }
        if (c.option("max_length") != null) {
            builder.maxLength(HubSuite.longValue(c.option("max_length")));
        }
        BytesParser<byte[]> parser;
        try {
            parser = builder.build();
        } catch (IllegalArgumentException e) {
            return c.refused() != null && c.refused().options() ? List.of()
                    : List.of("building the parser was refused: " + e.getMessage());
        }
        if (c.refused() != null && c.refused().options()) {
            return List.of("the parser was built, and the case refuses its options");
        }
        List<String> differences = new ArrayList<>();
        if (c.value() != null) {
            byte[] octets = HexFormat.of().parseHex((String) c.value());
            written(encoding, octets, c.written(), differences);
            return differences;
        }
        if (c.octets() != null) {
            byte[] octets = c.octets();
            octets(c, parser, octets, index -> index, differences);
            holds(c, encoding.tryParse(octets, 0, octets.length), parser, differences);
            return differences;
        }
        String text = c.input();
        boolean decoders = mayBeTheDecoders(encoding, text);
        String buffer = BEFORE + text + AFTER;
        int from = BEFORE.length();
        int to = from + text.length();
        IntUnaryOperator whole = index -> Case.codePoints(text, index);
        IntUnaryOperator ranged = index -> Case.codePoints(text, index - from);
        List<Read> reads = new ArrayList<>(List.of(
                new Read("parser.parse(String)", decoders, () -> parser.parse(text), whole),
                new Read("parser.parse(CharBuffer)", false, () -> parser.parse(CharBuffer.wrap(text)), whole),
                new Read("parser.parse(String, from, to)", decoders, () -> parser.parse(buffer, from, to), ranged),
                new Read("parser.parse(CharBuffer, from, to)", false,
                        () -> parser.parse(CharBuffer.wrap(buffer), from, to), ranged)));
        if (c.options() == null) {
            reads.add(new Read("encoding.parse(String)", decoders, () -> encoding.parse(text), whole));
            reads.add(new Read("encoding.parse(StringBuilder)", decoders,
                    () -> encoding.parse(new StringBuilder(text)), whole));
            reads.add(new Read("encoding.parse(CharBuffer, from, to)", false,
                    () -> encoding.parse(CharBuffer.wrap(buffer), from, to), ranged));
        }
        for (Read read : reads) {
            read.judge(c, differences);
        }
        refusing("a bound parser's parse(String, from, to, destination, offset)", c, decoders, text.length(), ranged,
                (destination, refusal) -> Readings.reading(parser, Readings.END, refusal).parse(buffer, from, to,
                        destination, 1), differences);
        boolean accepts = c.accepted() != null;
        BytesParser<Integer> bound = Readings.reading(parser, Readings.END, NEVER);
        same("a bound parser's tryParse", bound.tryParse(text).isPresent(), accepts, differences);
        same("a bound parser's tryParse(from, to)", bound.tryParse(buffer, from, to).isPresent(), accepts,
                differences);
        quiet("parser.tryParse", parser.tryParse(text), accepts, c, differences);
        quiet("parser.tryParse(from, to)", parser.tryParse(buffer, from, to), accepts, c, differences);
        same("parser.isValid", parser.isValid(text), accepts, differences);
        same("parser.isValid(from, to)", parser.isValid(buffer, from, to), accepts, differences);
        if (StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            byte[] octets = text.getBytes(StandardCharsets.UTF_8);
            octets(c, parser, octets, index -> {
                if (index < octets.length && (octets[index] & 0xC0) == 0x80) {
                    throw new IllegalArgumentException("the index " + index + " is inside a character");
                }
                return (int) new String(octets, 0, index, StandardCharsets.UTF_8).codePoints().count();
            }, differences);
        }
        if (c.options() == null) {
            quiet("encoding.tryParse", encoding.tryParse(text), accepts, c, differences);
            same("encoding.isValid", encoding.isValid(text), accepts, differences);
            same("encoding.isValid(from, to)", encoding.isValid(buffer, from, to), accepts, differences);
        }
        holds(c, encoding.tryParse(text), parser, differences);
        return differences;
    }

    /** Asks the parser's options of {@code held}, the octets the text is read to without them, and writes them. */
    private static void holds(Case c, Optional<byte[]> held, BytesParser<byte[]> parser, List<String> differences) {
        if (c.accepted() != null) {
            byte[] read = HexFormat.of().parseHex((String) c.accepted());
            if (parser.violation(read).isPresent()) {
                differences.add("parser.violation answered " + parser.violation(read).get());
            }
            written(parser.encoding(), read, c.written(), differences);
        } else if (c.refused().constraint() != null) {
            // The options are judged before the form, so only some of these texts hold octets to ask of.
            Optional<BytesConstraintException.Constraint> broken = held.flatMap(parser::violation);
            if (held.isPresent() && broken.map(b -> !names(b, c.refused().constraint())).orElse(true)) {
                differences.add(HubSuite.differs("parser.violation", c.refused().constraint(), broken));
            }
        }
    }

    /**
     * Every read of {@code text}, as an array of its own and as a range of a larger one. {@code characters} is an index
     * into {@code text} as the case counts it: in characters where it states a text, in octets where it states octets.
     */
    private static void octets(Case c, BytesParser<byte[]> parser, byte[] text, IntUnaryOperator characters,
                               List<String> differences) {
        octets(c, parser, text, 0, text.length, "byte[]", characters, differences);
        byte[] before = BEFORE.getBytes(StandardCharsets.UTF_8);
        byte[] after = AFTER.getBytes(StandardCharsets.UTF_8);
        byte[] buffer = Arrays.copyOf(before, before.length + text.length + after.length);
        System.arraycopy(text, 0, buffer, before.length, text.length);
        System.arraycopy(after, 0, buffer, before.length + text.length, after.length);
        octets(c, parser, buffer, before.length, before.length + text.length, "a range of byte[]",
                index -> characters.applyAsInt(index - before.length), differences);
    }

    private static void octets(Case c, BytesParser<byte[]> parser, byte[] buffer, int from, int to, String of,
                               IntUnaryOperator characters, List<String> differences) {
        BytesEncoding encoding = parser.encoding();
        boolean decoders = mayBeTheDecoders(encoding, buffer, from, to);
        boolean accepts = c.accepted() != null;
        new Read("parser.parse(" + of + ")", decoders, () -> parser.parse(buffer, from, to), characters)
                .judge(c, differences);
        refusing("a bound parser's parse(" + of + ", destination, offset)", c, decoders, to - from, characters,
                (destination, refusal) -> Readings.reading(parser, Readings.END, refusal).parse(buffer, from, to,
                        destination, 1), differences);
        same("a bound parser's tryParse(" + of + ")", Readings.reading(parser, Readings.END, NEVER)
                .tryParse(buffer, from, to).isPresent(), accepts, differences);
        quiet("parser.tryParse(" + of + ")", parser.tryParse(buffer, from, to), accepts, c, differences);
        same("parser.isValid(" + of + ")", parser.isValid(buffer, from, to), accepts, differences);
        if (c.options() == null) {
            new Read("encoding.parse(" + of + ")", decoders, () -> encoding.parse(buffer, from, to), characters)
                    .judge(c, differences);
            quiet("encoding.tryParse(" + of + ")", encoding.tryParse(buffer, from, to), accepts, c, differences);
            same("encoding.isValid(" + of + ")", encoding.isValid(buffer, from, to), accepts, differences);
        }
    }

    /** A read into the caller's array that answers a refusal through the caller's function. */
    @FunctionalInterface
    private interface Into {
        int parse(byte[] destination, BytesRefusal<Integer> refusal);
    }

    /** The refusal of a parser whose {@code tryParse} is asked, which never calls it. */
    private static final BytesRefusal<Integer> NEVER = BytesRefusal.of((buffer, from, to, read, reason, index) -> {
        throw new AssertionError("tryParse called its parser's refusal for " + reason);
    }, (buffer, from, to, broken, count, bound) -> {
        throw new AssertionError("tryParse called its parser's refusal for " + broken);
    });

    /**
     * Asks {@code into} with a refusal function that records what it is handed, and holds the record to the case: the
     * reason and index a syntax refusal names, which {@code characters} counts as the case does, or the option broken.
     * {@code length} is the text's, in its own units.
     */
    private static void refusing(String name, Case c, boolean mayDecode, int length, IntUnaryOperator characters,
                                 Into into, List<String> differences) {
        String[] answered = {null};
        BytesRefusal<Integer> refusal = new BytesRefusal<>() {
            @Override
            public Integer syntax(CharSequence buffer, int from, int to, BytesEncoding read, Reason reason,
                              int index) {
                answered[0] = reason + (index < 0 ? "" : " at " + characters.applyAsInt(index));
                return -1;
            }

            @Override
            public Integer decoder(CharSequence buffer, int from, int to, BytesEncoding read) {
                return syntax(buffer, from, to, read, Reason.DECODER, -1);
            }

            @Override
            public Integer constraint(CharSequence buffer, int from, int to, BytesConstraintException.Constraint broken,
                                  int count, long bound) {
                answered[0] = "the constraint " + broken.name();
                return -1;
            }
        };
        // A text holds fewer octets than it has units.
        byte[] destination = new byte[length + 2];
        int end;
        try {
            end = into.parse(destination, refusal);
        } catch (RuntimeException e) {
            differences.add(name + " raised " + e + ", expected " + answer(c));
            return;
        }
        if (c.accepted() != null) {
            String read = end < 0 ? null : HexFormat.of().formatHex(destination, 1, end);
            if (answered[0] != null || !c.accepted().equals(read)) {
                differences.add(name + " answered " + (answered[0] != null ? answered[0] : read) + ", expected "
                        + answer(c));
            }
            return;
        }
        HubSuite.Refusal expected = c.refused();
        String wanted = expected.constraint() != null ? "the constraint " + expected.constraint().toUpperCase(Locale.ROOT)
                : expected.reason() + (expected.index() == null ? "" : " at " + expected.index());
        // A decoder refuses a text's form, so a case that states a constraint is never answered so.
        boolean decoder = Reason.DECODER.name().equals(answered[0]) && mayDecode && expected.constraint() == null;
        if (end != -1 || answered[0] == null || !answered[0].equals(wanted) && !decoder) {
            differences.add(name + " answered " + (answered[0] != null ? answered[0] : "the end " + end)
                    + ", expected " + answer(c));
        }
    }

    /**
     * One raising entry point, whether {@code java.util.Base64} may refuse the text there, and what counts an index into
     * what it reads as the case does.
     */
    private record Read(String name, boolean mayDecode, Supplier<byte[]> call, IntUnaryOperator characters) {

        void judge(Case c, List<String> differences) {
            byte[] octets;
            try {
                octets = call.get();
            } catch (BytesParserException e) {
                switch (e) {
                    case BytesSyntaxException syntax -> refusal(c, syntax, differences);
                    case BytesConstraintException constraint -> refusal(c, constraint, differences);
                }
                return;
            } catch (RuntimeException e) {
                differences.add(name + " raised " + e + ", expected " + answer(c));
                return;
            }
            if (c.accepted() == null) {
                differences.add(name + " accepted " + HubSuite.describe(octets) + ", expected " + answer(c));
            } else if (!Arrays.equals(octets, HexFormat.of().parseHex((String) c.accepted()))) {
                differences.add(HubSuite.differs(name + " read", c.accepted(), HexFormat.of().formatHex(octets)));
            }
        }

        private void refusal(Case c, BytesConstraintException e, List<String> differences) {
            if (c.refused() == null || c.refused().constraint() == null
                    || !names(e.constraint(), c.refused().constraint())) {
                differences.add(name + " refused the constraint " + e.constraint() + ", expected " + answer(c));
                return;
            }
            Object option = c.option(c.refused().constraint());
            long bound = option != null ? HubSuite.longValue(option) : DEFAULT_MAX_LENGTH;
            if (e.bound() != bound) {
                differences.add(name + " refused " + e.constraint() + " at the bound " + e.bound() + ", expected "
                        + bound);
            }
        }

        private void refusal(Case c, BytesSyntaxException e, List<String> differences) {
            HubSuite.Refusal expected = c.refused();
            if (expected == null || expected.reason() == null) {
                differences.add(name + " refused " + e.reason() + " at " + e.index() + ", expected " + answer(c));
                return;
            }
            if (e.reason() == Reason.DECODER && mayDecode) {
                return;
            }
            Integer index = e.index() < 0 ? null : characters.applyAsInt(e.index());
            if (!e.reason().name().equals(expected.reason()) || !Objects.equals(index, expected.index())) {
                differences.add(name + " refused " + e.reason() + (index == null ? "" : " at " + index)
                        + ", expected " + answer(c));
            }
        }
    }

    /**
     * Whether the hub's {@code docs/differences.md} lets {@code text} be refused for {@code DECODER}, naming no
     * position: base64 or base64url of 24 characters or more whose length is right, each counted in code points.
     */
    private static boolean mayBeTheDecoders(BytesEncoding encoding, String text) {
        int characters = text.codePointCount(0, text.length());
        return encoding.quantum == 4 && characters >= 24 && characters % 4 == 0;
    }

    /**
     * The same of octets: 64 of them or more, and a whole number of quanta both in octets and in characters, each
     * maximal subpart of an ill-formed sequence one. The JDK's decoder is not asked: it writes one U+FFFD for the
     * first two octets of an encoded surrogate.
     */
    private static boolean mayBeTheDecoders(BytesEncoding encoding, byte[] text, int from, int to) {
        int characters = CodePoints.length(text, from, to);
        return encoding.quantum == 4 && to - from >= 64 && (to - from) % 4 == 0 && characters >= 24
                && characters % 4 == 0;
    }

    private static String answer(Case c) {
        return c.accepted() != null ? "the octets " + c.accepted() : HubSuite.expected(c.refused());
    }

    /** Whether the constant names the option: a port names a constraint as its option, in its own casing. */
    private static boolean names(BytesConstraintException.Constraint constraint, String option) {
        return constraint.name().equals(option.toUpperCase(Locale.ROOT));
    }

    private static void quiet(String name, Optional<byte[]> read, boolean accepts, Case c, List<String> differences) {
        if (read.isPresent() != accepts) {
            differences.add(name + (accepts ? " refused" : " accepted") + ", expected " + answer(c));
        } else if (accepts && !HexFormat.of().formatHex(read.get()).equals(c.accepted())) {
            differences.add(HubSuite.differs(name + " read", c.accepted(), HexFormat.of().formatHex(read.get())));
        }
    }

    private static void same(String name, boolean answered, boolean expected, List<String> differences) {
        if (answered != expected) {
            differences.add(name + " answered " + answered);
        }
    }

    private static void written(BytesEncoding encoding, byte[] octets, String expected, List<String> differences) {
        String text = encoding.text(octets);
        if (!text.equals(expected)) {
            differences.add(HubSuite.differs("text", expected, text));
        }
        byte[] padded = new byte[octets.length + 4];
        System.arraycopy(octets, 0, padded, 2, octets.length);
        String ranged = encoding.text(padded, 2, 2 + octets.length);
        if (!ranged.equals(expected)) {
            differences.add(HubSuite.differs("text(from, to)", expected, ranged));
        }
    }
}
