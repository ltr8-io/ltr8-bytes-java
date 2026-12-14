package io.ltr8.bytes;

import io.ltr8.bytes.BytesSyntaxException.Reason;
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
 * holds a lone surrogate has not.
 */
class HubVectorsTest {

    private static final Set<String> LENGTHS = Set.of("length", "min_length", "max_length");
    private static final Map<String, Format> FORMATS = Map.of(
            "base64", format("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
            "base64url", format("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
            "base32", format("LENGTH", "CHARACTER", "PADDING"),
            "base16", format("LENGTH", "CHARACTER"));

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
    private static final Counts COUNTS = new Counts(3256, Map.of());

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        return HubSuite.tests("ltr8-bytes", FORMATS, Set.of(), COUNTS, HubVectorsTest::judge);
    }

    private static List<String> judge(Case c) {
        BytesEncoding encoding = BytesEncoding.valueOf(c.format().toUpperCase(Locale.ROOT));
        BytesParser.Builder builder = encoding.parser();
        if (c.option("length") != null) {
            builder.length(HubSuite.longValue(c.option("length")));
        }
        if (c.option("min_length") != null) {
            builder.minLength(HubSuite.longValue(c.option("min_length")));
        }
        if (c.option("max_length") != null) {
            builder.maxLength(HubSuite.longValue(c.option("max_length")));
        }
        BytesParser parser;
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
        String text = c.input();
        String buffer = BEFORE + text + AFTER;
        int from = BEFORE.length();
        int to = from + text.length();
        IntUnaryOperator whole = index -> Case.codePoints(text, index);
        IntUnaryOperator ranged = index -> Case.codePoints(text, index - from);
        List<Read> reads = new ArrayList<>(List.of(
                new Read("parser.parse(String)", true, () -> parser.parse(text), whole),
                new Read("parser.parse(CharBuffer)", false, () -> parser.parse(CharBuffer.wrap(text)), whole),
                new Read("parser.parse(String, from, to)", true, () -> parser.parse(buffer, from, to), ranged),
                new Read("parser.parse(CharBuffer, from, to)", false,
                        () -> parser.parse(CharBuffer.wrap(buffer), from, to), ranged)));
        if (c.options() == null) {
            reads.add(new Read("encoding.parse(String)", true, () -> encoding.parse(text), whole));
            reads.add(new Read("encoding.parse(StringBuilder)", true,
                    () -> encoding.parse(new StringBuilder(text)), whole));
            reads.add(new Read("encoding.parse(CharBuffer, from, to)", false,
                    () -> encoding.parse(CharBuffer.wrap(buffer), from, to), ranged));
        }
        for (Read read : reads) {
            read.judge(c, text, encoding, differences);
        }
        refusing("parser.parse(String, from, to, destination, offset, refusal)", c, encoding, text, ranged,
                (destination, refusal) -> parser.parse(buffer, from, to, destination, 1, refusal), differences);
        boolean accepts = c.accepted() != null;
        quiet("parser.tryParse", parser.tryParse(text), accepts, c, differences);
        quiet("parser.tryParse(from, to)", parser.tryParse(buffer, from, to), accepts, c, differences);
        same("parser.isValid", parser.isValid(text), accepts, differences);
        same("parser.isValid(from, to)", parser.isValid(buffer, from, to), accepts, differences);
        if (StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            octets(c, parser, text, differences);
        }
        if (c.options() == null) {
            quiet("encoding.tryParse", encoding.tryParse(text), accepts, c, differences);
            same("encoding.isValid", encoding.isValid(text), accepts, differences);
            same("encoding.isValid(from, to)", encoding.isValid(buffer, from, to), accepts, differences);
        }
        if (accepts) {
            byte[] read = HexFormat.of().parseHex((String) c.accepted());
            if (parser.violation(read).isPresent()) {
                differences.add("parser.violation answered " + parser.violation(read).get());
            }
            written(encoding, read, c.written(), differences);
        } else if (c.refused().constraint() != null) {
            // The options are judged before the form, so only some of these texts hold octets to ask of.
            Optional<byte[]> held = encoding.tryParse(text);
            Optional<BytesConstraintException.Constraint> broken = held.flatMap(parser::violation);
            if (held.isPresent() && broken.map(b -> !names(b, c.refused().constraint())).orElse(true)) {
                differences.add(HubSuite.differs("parser.violation", c.refused().constraint(), broken));
            }
        }
        return differences;
    }

    /** Every read of the octets of {@code text}'s UTF-8, as a range of more. */
    private static void octets(Case c, BytesParser parser, String text, List<String> differences) {
        byte[] buffer = (BEFORE + text + AFTER).getBytes(StandardCharsets.UTF_8);
        int from = BEFORE.length();
        int to = buffer.length - AFTER.length();
        IntUnaryOperator characters = index -> {
            if ((buffer[index] & 0xC0) == 0x80) {
                throw new IllegalArgumentException("the index " + index + " is inside a character");
            }
            return (int) new String(buffer, from, index - from, StandardCharsets.UTF_8).codePoints().count();
        };
        boolean accepts = c.accepted() != null;
        new Read("parser.parse(byte[], from, to)", true, () -> parser.parse(buffer, from, to), characters)
                .judge(c, text, parser.encoding(), differences);
        refusing("parser.parse(byte[], from, to, destination, offset, refusal)", c, parser.encoding(), text, characters,
                (destination, refusal) -> parser.parse(buffer, from, to, destination, 1, refusal), differences);
        quiet("parser.tryParse(byte[], from, to)", parser.tryParse(buffer, from, to), accepts, c, differences);
        same("parser.isValid(byte[], from, to)", parser.isValid(buffer, from, to), accepts, differences);
    }

    /** A read into the caller's array that answers a refusal through the caller's function. */
    @FunctionalInterface
    private interface Into {
        int parse(byte[] destination, BytesRefusal refusal);
    }

    /**
     * Asks {@code into} with a refusal function that records what it is handed, and holds the record to the case: the
     * reason and index a syntax refusal names, which {@code characters} counts in the text's code points, or the option
     * broken.
     */
    private static void refusing(String name, Case c, BytesEncoding encoding, String text, IntUnaryOperator characters,
                                 Into into, List<String> differences) {
        String[] answered = {null};
        BytesRefusal refusal = new BytesRefusal() {
            @Override
            public int syntax(CharSequence buffer, int from, int to, BytesEncoding read, Reason reason,
                              int index) {
                answered[0] = reason + (index < 0 ? "" : " at " + characters.applyAsInt(index));
                return -1;
            }

            @Override
            public int constraint(CharSequence buffer, int from, int to, BytesConstraintException.Constraint broken,
                                  int count, long limit) {
                answered[0] = "the constraint " + broken.name();
                return -1;
            }
        };
        // Read as octets or as characters, a text holds fewer octets than its UTF-8 has bytes.
        byte[] destination = new byte[3 * text.length() + 2];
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
        boolean decoder = Reason.DECODER.name().equals(answered[0]) && mayBeTheDecoders(encoding, text);
        if (end != -1 || answered[0] == null || !answered[0].equals(wanted) && !decoder) {
            differences.add(name + " answered " + (answered[0] != null ? answered[0] : "the end " + end)
                    + ", expected " + answer(c));
        }
    }

    /**
     * One raising entry point, whether it may hand the text to {@code java.util.Base64}, and what counts an index into
     * the sequence it reads in the text's code points.
     */
    private record Read(String name, boolean mayDecode, Supplier<byte[]> call, IntUnaryOperator characters) {

        void judge(Case c, String text, BytesEncoding encoding, List<String> differences) {
            byte[] octets;
            try {
                octets = call.get();
            } catch (BytesSyntaxException e) {
                refusal(c, text, encoding, e, differences);
                return;
            } catch (BytesConstraintException e) {
                if (c.refused() == null || c.refused().constraint() == null
                        || !names(e.constraint(), c.refused().constraint())) {
                    differences.add(name + " refused the constraint " + e.constraint() + ", expected " + answer(c));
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

        private void refusal(Case c, String text, BytesEncoding encoding, BytesSyntaxException e,
                             List<String> differences) {
            HubSuite.Refusal expected = c.refused();
            if (expected == null || expected.reason() == null) {
                differences.add(name + " refused " + e.reason() + " at " + e.index() + ", expected " + answer(c));
                return;
            }
            if (e.reason() == Reason.DECODER && mayDecode && mayBeTheDecoders(encoding, text)) {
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
