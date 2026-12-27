package io.ltr8.bytes;

import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Counts;
import io.ltr8.vectors.HubSuite.Format;
import java.nio.CharBuffer;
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
 * The hub's conformance suite, which {@link HubSuite} reads, every case judged through each entry point of a
 * {@link BytesFormat} of its options, by {@link FormatReads}: whole and over a range, as a {@code String}, which base64
 * of 24 characters or more hands to {@code java.util.Base64}, and as a {@code CharBuffer}, which the library always
 * scans, each held to the case's reason and index, since a text the JDK refuses is scanned for both; through the
 * caller's refusal; and as the octets of its UTF-8, for every text that has one, which one that holds a lone surrogate
 * has not. Octets, a text's or a case's own, are an array of nothing else and a range of a larger one: past the end of
 * the first a read raises, and past the end of the second it finds what is no part of the text.
 */
class HubVectorsTest {

    private static final Set<String> LENGTHS = Set.of("length", "min_length", "max_length");
    static final String MISSING_PADDING = "allow_missing_padding";
    // Every format names the option: base32 and base16 make no parser with it set, and read as without it unset.
    private static final Set<String> OPTIONS = Set.of("length", "min_length", "max_length", MISSING_PADDING);
    private static final Map<String, Format> FORMATS = Map.of(
            "base64", format("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
            "base64url", format("LENGTH", "CHARACTER", "PADDING", "TRAILING"),
            "base32", format("LENGTH", "CHARACTER", "PADDING"),
            "base16", format("LENGTH", "CHARACTER"));

    private static final long DEFAULT_MAX_LENGTH = 16_777_216;

    // Text about a range, so that a refusal's index is seen to count from the start of the caller's buffer.
    static final String BEFORE = "xyz";
    static final String AFTER = "TWFu";

    private static Format format(String... reasons) {
        Map<String, Boolean> indexed = new HashMap<>();
        for (String reason : reasons) {
            indexed.put(reason, !reason.equals("LENGTH"));
        }
        return new Format(OPTIONS, indexed, LENGTHS);
    }

    /** What the suite at {@code SUITE_PIN} comes to: the cases asked, and none skipped. It changes with the pin. */
    private static final Counts COUNTS = new Counts(6074, Map.of());

    @TestFactory
    List<DynamicTest> everyCaseOfTheHubsSuiteHolds() {
        return HubSuite.tests("ltr8-bytes", FORMATS, Set.of(), COUNTS, HubVectorsTest::judge);
    }

    private static List<String> judge(Case c) {
        List<String> differences = new ArrayList<>();
        FormatReads.judge(c, differences);
        return differences;
    }

    /** One raising entry point, and what counts an index into what it reads as the case does. */
    record Read(String name, Supplier<byte[]> call, IntUnaryOperator characters) {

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
            Integer index = e.index() < 0 ? null : characters.applyAsInt(e.index());
            if (!e.reason().name().equals(expected.reason()) || !Objects.equals(index, expected.index())) {
                differences.add(name + " refused " + e.reason() + (index == null ? "" : " at " + index)
                        + ", expected " + answer(c));
            }
        }
    }

    static String answer(Case c) {
        return c.accepted() != null ? "the octets " + c.accepted() : HubSuite.expected(c.refused());
    }

    /** Whether the constant names the option: a port names a constraint as its option, in its own casing. */
    static boolean names(BytesConstraintException.Constraint constraint, String option) {
        return constraint.name().equals(option.toUpperCase(Locale.ROOT));
    }

    static void quiet(String name, Optional<byte[]> read, boolean accepts, Case c, List<String> differences) {
        if (read.isPresent() != accepts) {
            differences.add(name + (accepts ? " refused" : " accepted") + ", expected " + answer(c));
        } else if (accepts && !HexFormat.of().formatHex(read.get()).equals(c.accepted())) {
            differences.add(HubSuite.differs(name + " read", c.accepted(), HexFormat.of().formatHex(read.get())));
        }
    }

    static void same(String name, boolean answered, boolean expected, List<String> differences) {
        if (answered != expected) {
            differences.add(name + " answered " + answered);
        }
    }
}
