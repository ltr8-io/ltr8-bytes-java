package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A format answers every text as the parser of the same options does: the same octets, or the same refusal, of the
 * same type, reason, index, constraint, count, bound and message, over generated texts, whole, ranged and as octets.
 * It holds the formats to the parsers they stand beside, and goes when the parsers do.
 */
class FormatParserAgreementTest {

    private static final String CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/-_=  $\u00e9";

    private record Pair(BytesParser<byte[]> parser, BytesFormat format) {
    }

    private static List<Pair> pairs(BytesEncoding encoding) {
        boolean padded = encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL;
        return List.of(new Pair(encoding.parser().build(), BytesFormat.builder().encoding(encoding).build()),
                new Pair(encoding.parser().length(6).build(), BytesFormat.builder().encoding(encoding).length(6)
                        .build()),
                new Pair(encoding.parser().minLength(3).maxLength(12).build(), BytesFormat.builder()
                        .encoding(encoding).minLength(3).maxLength(12).build()),
                new Pair(encoding.parser().allowMissingPadding(padded).build(), BytesFormat.builder()
                        .encoding(encoding).allowMissingPadding(padded).build()));
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void everyTextIsAnsweredAsTheParserAnswersIt(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() * 7919L);
        for (Pair pair : pairs(encoding)) {
            for (int n = 0; n < 4_000; n++) {
                String text = text(random, encoding);
                String buffer = "<" + text + ">";
                byte[] octets = buffer.getBytes(StandardCharsets.UTF_8);
                same(text, () -> pair.parser().parse(text), () -> pair.format().readBytes(text));
                same(text, () -> pair.parser().parse(buffer, 1, buffer.length() - 1),
                        () -> pair.format().readBytes(buffer, 1, buffer.length() - 1));
                same(text, () -> pair.parser().parse(new StringBuilder(text)),
                        () -> pair.format().readBytes(new StringBuilder(text)));
                same(text, () -> pair.parser().parse(octets, 1, octets.length - 1),
                        () -> pair.format().readBytes(octets, 1, octets.length - 1));
                assertEquals(pair.parser().isValid(text), pair.format().isValid(text), text);
                assertEquals(pair.parser().tryParse(text).isPresent(), pair.format().tryReadBytes(text).isPresent(),
                        text);
                assertEquals(pair.parser().count(buffer, 1, buffer.length() - 1),
                        pair.format().count(buffer, 1, buffer.length() - 1), text);
            }
        }
    }

    /** A text of the encoding, written from random octets, then perhaps changed at one place, or one of noise. */
    private static String text(Random random, BytesEncoding encoding) {
        byte[] octets = new byte[random.nextInt(40)];
        random.nextBytes(octets);
        StringBuilder text = new StringBuilder(encoding.text(octets));
        switch (random.nextInt(4)) {
            case 0 -> {
            }
            case 1 -> {
                if (!text.isEmpty()) {
                    text.setCharAt(random.nextInt(text.length()), CHARACTERS.charAt(random.nextInt(CHARACTERS.length())));
                }
            }
            case 2 -> text.setLength(Math.max(0, text.length() - 1 - random.nextInt(3)));
            default -> {
                text.setLength(0);
                for (int i = random.nextInt(30); i > 0; i--) {
                    text.append(CHARACTERS.charAt(random.nextInt(CHARACTERS.length())));
                }
            }
        }
        return text.toString();
    }

    private static void same(String text, Supplier<byte[]> parser, Supplier<byte[]> format) {
        Object expected = answer(parser);
        Object actual = answer(format);
        if (expected instanceof byte[] octets) {
            assertArrayEquals(octets, (byte[]) actual, text);
        } else {
            assertEquals(expected, actual, text);
        }
    }

    private static Object answer(Supplier<byte[]> read) {
        try {
            return read.get();
        } catch (BytesSyntaxException e) {
            return "syntax " + e.reason() + " " + e.index() + " " + e.getMessage();
        } catch (BytesConstraintException e) {
            return "constraint " + e.constraint() + " " + e.count() + " " + e.bound() + " " + e.getMessage();
        }
    }
}
