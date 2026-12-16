package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.unicode.units.CodePoints;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A read of a range reads nothing outside it, and refuses what is no text by the library's own refusal alone. A refused
 * text's length is judged in characters, as UTF-8 decodes the octets, each maximal subpart of an ill-formed sequence
 * one, so a range of another number of octets than whole quanta is scanned too. In an array that is the range and no
 * more, an index outside it raises; in larger arrays that differ about the range, an octet read from outside could
 * change an answer.
 */
class OctetRangeTest {

    private static String hex(byte[] octets) {
        return HexFormat.of().formatHex(octets);
    }

    private static String outcome(int from, Supplier<String> read) {
        try {
            return read.get();
        } catch (BytesSyntaxException e) {
            return e.reason() + " " + (e.index() < 0 ? -1 : e.index() - from);
        } catch (BytesConstraintException e) {
            return e.constraint() + " " + e.count();
        }
    }

    /** Answers a refusal as the text {@link #outcome} gives the exception. */
    private static final class Told implements BytesRefusal<Integer> {

        private String told;

        @Override
        public Integer syntax(CharSequence text, int from, int to, BytesEncoding encoding, Reason reason, int index) {
            told = reason + " " + (index < 0 ? -1 : index - from);
            return -7;
        }

        @Override
        public Integer decoder(CharSequence text, int from, int to, BytesEncoding encoding) {
            return syntax(text, from, to, encoding, Reason.DECODER, -1);
        }

        @Override
        public Integer constraint(CharSequence text, int from, int to, Constraint constraint, int count, long bound) {
            told = constraint + " " + count;
            return -7;
        }
    }

    @FunctionalInterface
    private interface Into {
        int read(byte[] destination, BytesRefusal<Integer> refusal);
    }

    private static String into(int from, int count, Into read) {
        byte[] destination = new byte[Math.max(count, 0)];
        Told told = new Told();
        int end = read.read(destination, told);
        assertEquals(told.told == null ? destination.length : -7, end);
        String answer = told.told == null ? hex(destination) : told.told;
        assertEquals(answer, outcome(from, () -> {
            read.read(destination, BytesRefusal.throwing());
            return hex(destination);
        }));
        return answer;
    }

    /** What every read of the octets over {@code [from, to)} answers, which is one answer, and the count. */
    private static String read(BytesEncoding encoding, byte[] text, int from, int to) {
        BytesParser<byte[]> parser = ConfigurableParserTest.readyMade(encoding);
        BytesParser<byte[]> bounded = encoding.parser().maxLength(1_000).build();
        int count = encoding.count(text, from, to);
        String answer = outcome(from, () -> hex(encoding.parse(text, from, to)));
        assertEquals(answer, outcome(from, () -> hex(parser.parse(text, from, to))));
        assertEquals(answer, outcome(from, () -> hex(bounded.parse(text, from, to))));
        assertEquals(answer, into(from, count, (d, refusal) -> Readings.reading(parser, Readings.END, refusal)
                .parse(text, from, to, d, 0)));
        assertEquals(answer, into(from, count, (d, refusal) -> Readings.reading(bounded, Readings.END, refusal)
                .parse(text, from, to, d, 0)));
        Optional<String> quiet = answer.contains(" ") ? Optional.empty() : Optional.of(answer);
        assertEquals(quiet, encoding.tryParse(text, from, to).map(OctetRangeTest::hex));
        assertEquals(quiet, parser.tryParse(text, from, to).map(OctetRangeTest::hex));
        assertEquals(quiet.isPresent(), encoding.isValid(text, from, to));
        assertEquals(quiet.isPresent(), parser.isValid(text, from, to));
        return answer + ", count " + count;
    }

    /** {@link #read} of {@code octets} alone, and within larger arrays, each of one octet about the range. */
    private static String readEverywhere(BytesEncoding encoding, byte[] octets) {
        String alone = read(encoding, octets, 0, octets.length);
        for (int about : new int[] {'0', 'A', '=', 0x80, 0xFF}) {
            for (int before : new int[] {0, 3}) {
                byte[] larger = new byte[before + octets.length + 8];
                Arrays.fill(larger, (byte) about);
                System.arraycopy(octets, 0, larger, before, octets.length);
                assertEquals(alone, read(encoding, larger, before, before + octets.length),
                        () -> encoding + " " + hex(octets) + " at " + before + " among " + Integer.toHexString(about));
            }
        }
        return alone;
    }

    @Test
    void anOddNumberOfOctetsThatIsAnEvenNumberOfCharactersIsRefusedInBase16() {
        for (String[] each : new String[][] {{"3034646262e282", "CHARACTER 5"}, {"e282", "LENGTH -1"},
                {"30e282", "CHARACTER 1"}, {"e28230", "CHARACTER 0"}, {"303430f09f98", "CHARACTER 3"},
                {"30343080", "CHARACTER 3"}, {"80", "LENGTH -1"}, {"3080e282", "LENGTH -1"}}) {
            String answer = readEverywhere(BytesEncoding.BASE16, HexFormat.of().parseHex(each[0]));
            assertEquals(each[1], answer.substring(0, answer.indexOf(',')), each[0]);
        }
    }

    /**
     * Characters cut short, each of two or three octets and one character, in any place of a whole quantum, a short
     * one, and one they fill.
     */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void octetsOfACharacterCutShortCountOneWhereverTheyStand(BytesEncoding encoding) {
        for (String cut : List.of("\u00E2\u0082", "\u00F0\u009F\u0098", "\u00F0\u009F")) {
            for (String text : List.of("", "AA", "AA==", "AAA=", "AAAA", "AA======", "AAAAAAA=", "AAAAAAAA")) {
                for (int more = 1; more <= 9; more++) {
                    for (int at = 0; at <= text.length(); at++) {
                        byte[] octets = (text.substring(0, at) + cut.repeat(more) + text.substring(at))
                                .getBytes(StandardCharsets.ISO_8859_1);
                        String answer = readEverywhere(encoding, octets);
                        assertEquals((text.length() + more) % encoding.quantum != 0, answer.startsWith("LENGTH"),
                                answer);
                    }
                }
            }
        }
    }

    /**
     * Every length to 40, and some that the JDK is given, of octets of the alphabet, padding, octets that continue a
     * character and any at all.
     */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void octetsThatAreNoUtf8AreReadWithinTheRangeAndRefusedByTheLibraryAlone(BytesEncoding encoding) {
        Random random = new Random(80 + encoding.ordinal());
        String alphabet = EquivalenceTest.alphabetOf(encoding);
        List<String> reasons = new ArrayList<>();
        int[] lengths = IntStream.concat(IntStream.rangeClosed(0, 40), IntStream.of(63, 64, 65, 68, 72, 96)).toArray();
        for (int length : lengths) {
            for (int n = 0; n < 400; n++) {
                byte[] octets = new byte[length];
                int others = random.nextInt(1, 12);
                for (int i = 0; i < length; i++) {
                    octets[i] = (byte) (random.nextInt(others) > 0 ? alphabet.charAt(random.nextInt(alphabet.length()))
                            : switch (random.nextInt(4)) {
                                case 0 -> '=';
                                case 1 -> random.nextInt(256);
                                default -> random.nextInt(0x80, 0xC0);
                            });
                }
                if (random.nextInt(3) == 0) {
                    int pads = random.nextInt(Math.min(length, 7) + 1);
                    Arrays.fill(octets, length - pads, length, (byte) '=');
                }
                String answer = readEverywhere(encoding, octets);
                // Not the JDK's decoder, which writes one U+FFFD for the first two octets of an encoded surrogate.
                int characters = CodePoints.length(octets);
                assertEquals(characters % encoding.quantum != 0, answer.startsWith("LENGTH"), () -> hex(octets));
                reasons.add(answer.split(" ")[0]);
            }
        }
        for (Reason reason : List.of(Reason.LENGTH, Reason.CHARACTER)) {
            assertTrue(reasons.contains(reason.name()), () -> "no text was refused for " + reason);
        }
    }

    /** A sequence that raises for a character outside the range it was made of. */
    private record Fenced(String text, int from, int to) implements CharSequence {

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public char charAt(int index) {
            assertTrue(index >= from && index < to, () -> index + " is read, outside " + from + " to " + to);
            return text.charAt(index);
        }

        @Override
        public CharSequence subSequence(int start, int end) {
            return text.substring(start, end);
        }
    }

    /** Text held as characters counts a surrogate pair once, and so has the same two lengths. */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aRangeOfCharactersIsReadWithinItToo(BytesEncoding encoding) {
        Random random = new Random(90 + encoding.ordinal());
        String alphabet = EquivalenceTest.alphabetOf(encoding);
        for (int n = 0; n < 20_000; n++) {
            StringBuilder text = new StringBuilder();
            for (int length = random.nextInt(20), i = 0; i < length; i++) {
                text.append(switch (random.nextInt(12)) {
                    case 0 -> "=";
                    case 1 -> "😀";
                    case 2 -> random.nextBoolean() ? "\uD83D" : "\uDE00";
                    default -> alphabet.charAt(random.nextInt(alphabet.length()));
                });
            }
            String whole = text.toString();
            Fenced within = new Fenced("\uD83D0" + whole + "0\uDE00", 2, 2 + whole.length());
            assertEquals(outcome(0, () -> hex(encoding.parse(CharBuffer.wrap(whole)))),
                    outcome(2, () -> hex(encoding.parse(within, 2, 2 + whole.length()))), whole);
        }
    }
}
