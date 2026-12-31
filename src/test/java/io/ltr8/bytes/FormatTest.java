package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesFormat.WriteRefusal;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A {@link BytesFormat}: every write read back by the same format to the same octets, over generated octets and
 * several formats of each encoding; the spellings a write chooses; each refusal of a read and of a write, through the
 * library's refusals and the caller's; the value function given at the read; and the builder.
 */
class FormatTest {

    /** Formats of {@code encoding} that admit {@code count} octets: none set, the bounds, and the exact length. */
    private static List<BytesFormat> admitting(BytesEncoding encoding, int count) {
        List<BytesFormat> formats = new ArrayList<>(List.of(BytesFormat.builder().encoding(encoding).build(),
                BytesFormat.builder().encoding(encoding).length(count).build(),
                BytesFormat.builder().encoding(encoding).minLength(count).maxLength(count + 3).build(),
                BytesFormat.builder().encoding(encoding).maxLength(134_217_728).build()));
        if (encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL) {
            formats.add(BytesFormat.builder().encoding(encoding).allowMissingPadding(true).build());
        }
        return formats;
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void everyWriteReadsBackToTheSameOctets(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() * 31L);
        for (int count = 0; count <= 70; count++) {
            for (int n = 0; n < 12; n++) {
                byte[] octets = new byte[count];
                random.nextBytes(octets);
                for (BytesFormat format : admitting(encoding, count)) {
                    StringBuilder sink = new StringBuilder("<");
                    format.write(sink, octets);
                    String text = sink.substring(1);
                    assertEquals(text.length(), encoding.textLength(count));
                    assertArrayEquals(octets, format.readBytes(sink, 1, sink.length()));
                    assertArrayEquals(octets, format.readBytes(text));
                    assertEquals(text, format.readString(text), "the text as given");
                    byte[] destination = new byte[text.length() + 6];
                    int end = format.write(destination, 3, octets, 0, count);
                    assertEquals(3 + text.length(), end);
                    assertEquals(text, new String(destination, 3, text.length(), StandardCharsets.US_ASCII));
                    assertArrayEquals(octets, format.readBytes(destination, 3, end));
                    byte[] read = new byte[count + 2];
                    assertEquals(1 + count, format.read(read, 1, destination, 3, end));
                    assertArrayEquals(octets, Arrays.copyOfRange(read, 1, 1 + count));
                    StringBuilder again = new StringBuilder();
                    format.write(again, text);
                    assertEquals(text, again.toString(), "a String is written as given");
                    assertEquals(Optional.empty(), Formats.refusedFor(format, octets));
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aWriteByPartsWritesTheRangeTheValueFunctionIsHanded(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() + 5);
        byte[] buffer = new byte[40];
        random.nextBytes(buffer);
        BytesFormat format = BytesFormat.builder().encoding(encoding).build();
        for (int from = 0; from <= buffer.length; from += 3) {
            for (int to = from; to <= buffer.length; to += 5) {
                StringBuilder whole = new StringBuilder();
                format.write(whole, Arrays.copyOfRange(buffer, from, to));
                StringBuilder ranged = new StringBuilder();
                format.write(ranged, buffer, from, to);
                assertEquals(whole.toString(), ranged.toString());
                int[] handed = format.readValue(ranged, (octets, f, t) -> new int[] {f, t, octets.length});
                assertEquals(0, handed[0]);
                assertEquals(to - from, handed[1]);
                assertEquals(to - from, handed[2], "a new array of exactly the octets");
            }
        }
    }

    /**
     * A read of a range reads the range alone, from above 0 to below the end of the sequence, of characters of each
     * host type and of octets: each quiet read answers the text or the octets of the range, and each read, check and
     * count the same. The text about the range is of no alphabet, so a read that takes any of it in is refused.
     */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void aReadOfARangeReadsTheRangeAlone(BytesEncoding encoding) {
        Random random = new Random(encoding.ordinal() * 17L + 3);
        BytesValue<byte[]> copy = (octets, f, t) -> Arrays.copyOfRange(octets, f, t);
        BytesFormat format = BytesFormat.builder().encoding(encoding).build();
        for (int count = 0; count <= 9; count++) {
            byte[] octets = new byte[count];
            random.nextBytes(octets);
            StringBuilder written = new StringBuilder();
            format.write(written, octets);
            String text = written.toString();
            String around = "!#" + text + "%&";
            int from = 2;
            int to = from + text.length();
            List<CharSequence> buffers = List.of(around, new StringBuilder(around), CharBuffer.wrap(around));
            for (CharSequence buffer : buffers) {
                String of = buffer.getClass().getSimpleName() + " of " + count;
                assertEquals(Optional.of(text), format.tryReadString(buffer, from, to), of);
                assertArrayEquals(octets, format.tryReadBytes(buffer, from, to).orElseThrow(), of);
                assertArrayEquals(octets, format.tryReadValue(buffer, from, to, copy).orElseThrow(), of);
                byte[] destination = new byte[count + 2];
                assertEquals(OptionalInt.of(1 + count), format.tryRead(destination, 1, buffer, from, to), of);
                assertArrayEquals(octets, Arrays.copyOfRange(destination, 1, 1 + count), of);
                assertEquals(text, format.readString(buffer, from, to), of);
                assertArrayEquals(octets, format.readBytes(buffer, from, to), of);
                assertArrayEquals(octets, format.readValue(buffer, from, to, copy), of);
                assertEquals(1 + count, format.read(new byte[count + 2], 1, buffer, from, to), of);
                assertTrue(format.isValid(buffer, from, to), of);
                assertEquals(count, format.count(buffer, from, to), of);
            }
            byte[] ascii = around.getBytes(StandardCharsets.US_ASCII);
            String of = "byte[] of " + count;
            assertEquals(Optional.of(text), format.tryReadString(ascii, from, to), of);
            assertArrayEquals(octets, format.tryReadBytes(ascii, from, to).orElseThrow(), of);
            assertArrayEquals(octets, format.tryReadValue(ascii, from, to, copy).orElseThrow(), of);
            byte[] destination = new byte[count + 2];
            assertEquals(OptionalInt.of(1 + count), format.tryRead(destination, 1, ascii, from, to), of);
            assertArrayEquals(octets, Arrays.copyOfRange(destination, 1, 1 + count), of);
            assertEquals(text, format.readString(ascii, from, to), of);
            assertArrayEquals(octets, format.readBytes(ascii, from, to), of);
            assertArrayEquals(octets, format.readValue(ascii, from, to, copy), of);
            assertEquals(1 + count, format.read(new byte[count + 2], 1, ascii, from, to), of);
            assertTrue(format.isValid(ascii, from, to), of);
            assertEquals(count, format.count(ascii, from, to), of);
            assertFalse(format.isValid(around), "the text about the range is read by no format");
        }
    }

    /**
     * The spellings a write chooses, where a read admits more than one: the padding written always, base32 in upper case,
     * base16 in lower case, the bits after the last octet zero, and no line break. {@code readString} keeps the text
     * as given, so a spelling a read admits and a write does not choose survives only there.
     */
    @Test
    void aWriteChoosesOneSpellingOfTheOctetsAndReadStringKeepsTheOneGiven() {
        BytesFormat base64 = BytesFormat.STANDARD;
        assertEquals("TQ==", written(base64, base64.readBytes("TR==")), "trailing bits are written zero");
        assertEquals("TR==", base64.readString("TR=="));
        BytesFormat base16 = BytesFormat.builder().encoding(BytesEncoding.BASE16).build();
        assertEquals("deadbeef", written(base16, base16.readBytes("DEADbeef")), "base16 is written in lower case");
        assertEquals("DEADbeef", base16.readString("DEADbeef"));
        BytesFormat base32 = BytesFormat.builder().encoding(BytesEncoding.BASE32).build();
        assertEquals("MY======", written(base32, base32.readBytes("MZ======")));
        BytesFormat jws = BytesFormat.builder().encoding(BytesEncoding.BASE64URL).allowMissingPadding(true).build();
        assertEquals("TQ==", written(jws, jws.readBytes("TQ")), "a write pads always, under the option too");
        assertEquals("TQ", jws.readString("TQ"));
        assertEquals("TWE=", written(jws, jws.readBytes("TWE")));
        byte[] long64 = new byte[100];
        assertEquals(-1, written(base64, long64).indexOf('\n'), "no line break, at any length");
    }

    private static String written(BytesFormat format, byte[] octets) {
        StringBuilder sink = new StringBuilder();
        format.write(sink, octets);
        return sink.toString();
    }

    @Test
    void theStandardFormatIsBase64OfNoOptionAndTheLibrarysRefusals() {
        BytesFormat standard = BytesFormat.STANDARD;
        assertEquals(BytesEncoding.BASE64, standard.encoding());
        assertEquals(OptionalLong.empty(), standard.length());
        assertEquals(0, standard.minLength());
        assertEquals(16_777_216, standard.maxLength());
        assertFalse(standard.allowMissingPadding());
        assertArrayEquals(new byte[] {0x4D, 0x61, 0x6E}, standard.readBytes("TWFu"));
        BytesSyntaxException refused = assertThrows(BytesSyntaxException.class, () -> standard.readBytes("TW$u"));
        assertEquals(Reason.CHARACTER, refused.reason());
        assertEquals(2, refused.index());
    }

    /** A write is held to the bound a read of its text is: 16 MiB unless an option sets another. */
    @Test
    void aWriteIsRefusedWhereTheReadOfItsTextWouldBe() {
        BytesFormat four = BytesFormat.builder().encoding(BytesEncoding.BASE16).length(4).build();
        StringBuilder sink = new StringBuilder("x");
        BytesConstraintException refused = assertThrows(BytesConstraintException.class,
                () -> four.write(sink, new byte[5]));
        assertEquals(Constraint.LENGTH, refused.constraint());
        assertEquals(5, refused.count());
        assertEquals(4, refused.bound());
        assertEquals("x", sink.toString(), "a refused write appends nothing");
        assertEquals(Optional.of(Constraint.LENGTH), Formats.refusedFor(four, new byte[5]));
        assertEquals(Optional.of(Constraint.LENGTH), Formats.refusedFor(four, new byte[9], 2, 9));
        assertEquals(Optional.empty(), Formats.refusedFor(four, new byte[9], 2, 6));
        byte[] destination = new byte[20];
        Arrays.fill(destination, (byte) '.');
        assertThrows(BytesConstraintException.class, () -> four.write(destination, 0, new byte[3], 0, 3));
        for (byte b : destination) {
            assertEquals('.', b, "a refused write writes nothing");
        }
        byte[] big = new byte[16_777_217];
        BytesConstraintException bound = assertThrows(BytesConstraintException.class,
                () -> BytesFormat.STANDARD.write(new StringBuilder(), big));
        assertEquals(Constraint.MAX_LENGTH, bound.constraint());
        assertEquals(16_777_216, bound.bound());
        assertEquals(Optional.of(Constraint.MAX_LENGTH), Formats.refusedFor(BytesFormat.STANDARD, big));
        assertEquals(Optional.empty(), Formats.refusedFor(BytesFormat.builder().maxLength(16_777_217).build(), big));
        BytesFormat least = BytesFormat.builder().minLength(2).build();
        assertEquals(Constraint.MIN_LENGTH, assertThrows(BytesConstraintException.class,
                () -> least.write(new StringBuilder(), new byte[1])).constraint());
    }

    @Test
    void aStringIsWrittenAsGivenAndRefusedAsItsReadIs() {
        BytesFormat four = BytesFormat.builder().encoding(BytesEncoding.BASE16).length(4).build();
        StringBuilder sink = new StringBuilder("x");
        four.write(sink, "DEADbeef");
        assertEquals("xDEADbeef", sink.toString());
        for (String text : List.of("DEADbee", "DEADbeeZ", "DEADbeefaa", "", "\uD83D\uDE00\uD83D\uDE00aaaa")) {
            RuntimeException read = assertThrows(BytesParserException.class, () -> four.readString(text));
            RuntimeException write = assertThrows(BytesParserException.class, () -> four.write(sink, text));
            assertEquals(read.getClass(), write.getClass(), text);
            assertEquals(read.getMessage(), write.getMessage(), text);
            if (read instanceof BytesSyntaxException syntax) {
                assertEquals(syntax.reason(), ((BytesSyntaxException) write).reason());
                assertEquals(syntax.index(), ((BytesSyntaxException) write).index());
            } else {
                assertEquals(((BytesConstraintException) read).constraint(),
                        ((BytesConstraintException) write).constraint());
            }
            assertEquals("xDEADbeef", sink.toString(), "a refused write appends nothing");
        }
    }

    /** What a refusal of a test's own answers, so that the exception thrown is seen to be the one it made. */
    private static final class Refused extends RuntimeException {
        final String why;

        Refused(String why) {
            super(why, null, false, false);
            this.why = why;
        }
    }

    @Test
    void aRefusalIsTheCallersOwnExceptionForEveryRead() {
        List<String> handed = new ArrayList<>();
        BytesFormat format = BytesFormat.builder().encoding(BytesEncoding.BASE16).maxLength(2)
                .readRefusal(new ReadRefusal() {
                    @Override
                    public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format,
                            Reason reason, int index) {
                        handed.add(text.subSequence(from, to) + " " + format.encoding() + " " + reason + " " + index);
                        return new Refused("syntax");
                    }

                    @Override
                    public RuntimeException length(CharSequence text, int from, int to, BytesFormat format,
                            Constraint constraint, long count, long bound) {
                        handed.add(text.subSequence(from, to) + " " + constraint + " " + count + " " + bound);
                        return new Refused("constraint");
                    }
                })
                .writeRefusal(new WriteRefusal() {
                    @Override
                    public RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason,
                            int index) {
                        handed.add("write " + text + " " + reason + " " + index);
                        return new Refused("write syntax");
                    }

                    @Override
                    public RuntimeException length(BytesFormat format, Constraint constraint, long count,
                            long bound) {
                        handed.add("write " + format.encoding() + " " + constraint + " " + count + " " + bound);
                        return new Refused("write constraint");
                    }
                }).build();
        assertEquals("syntax", assertThrows(Refused.class, () -> format.readBytes("[0z]", 1, 3)).why);
        assertEquals("constraint", assertThrows(Refused.class, () -> format.readString("aabbcc")).why);
        assertEquals("syntax", assertThrows(Refused.class, () -> format.readValue("0z".getBytes(
                StandardCharsets.US_ASCII), 0, 2, (octets, from, to) -> "never")).why);
        assertEquals("syntax", assertThrows(Refused.class, () -> format.read(new byte[4], 0, "0z")).why);
        assertEquals("write syntax", assertThrows(Refused.class, () -> format.write(new StringBuilder(), "0z")).why);
        assertEquals("write constraint", assertThrows(Refused.class,
                () -> format.write(new StringBuilder(), "aabbcc")).why);
        assertEquals("write constraint", assertThrows(Refused.class,
                () -> format.write(new StringBuilder(), new byte[] {1, 2, 3})).why);
        assertEquals("write constraint", assertThrows(Refused.class,
                () -> format.write(new StringBuilder(), new byte[] {9, 1, 2, 3, 9}, 1, 4)).why);
        assertEquals("write constraint", assertThrows(Refused.class,
                () -> format.write(new byte[10], 0, new byte[] {9, 1, 2, 3}, 1, 4)).why);
        assertEquals(List.of("0z BASE16 CHARACTER 2", "aabbcc MAX_LENGTH 3 2", "0z BASE16 CHARACTER 1",
                "0z BASE16 CHARACTER 1", "write 0z CHARACTER 1", "write BASE16 MAX_LENGTH 3 2",
                "write BASE16 MAX_LENGTH 3 2", "write BASE16 MAX_LENGTH 3 2", "write BASE16 MAX_LENGTH 3 2"), handed);
    }

    @Test
    void noQuietReadCallsARefusal() {
        ReadRefusal never = new ReadRefusal() {
            @Override
            public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                    int index) {
                throw new AssertionError("the refusal was called for " + reason);
            }

            @Override
            public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint,
                    long count, long bound) {
                throw new AssertionError("the refusal was called for " + constraint);
            }
        };
        BytesFormat format = BytesFormat.builder().maxLength(30).readRefusal(never).build();
        String long64 = "A".repeat(44);
        for (String text : List.of("TW$u", "TWF", "TQ==" + "=", long64, "A".repeat(39) + "$")) {
            byte[] octets = text.getBytes(StandardCharsets.ISO_8859_1);
            assertEquals(Optional.empty(), format.tryReadBytes(text), text);
            assertEquals(Optional.empty(), format.tryReadBytes(octets, 0, octets.length), text);
            assertEquals(Optional.empty(), format.tryReadString(text), text);
            assertEquals(Optional.empty(), format.tryReadString(octets, 0, octets.length), text);
            assertEquals(Optional.empty(), format.tryReadValue(text, (o, f, t) -> "never"), text);
            assertEquals(OptionalInt.empty(), format.tryRead(new byte[64], 0, text), text);
            assertEquals(OptionalInt.empty(), format.tryRead(new byte[64], 0, octets, 0, octets.length), text);
            assertFalse(format.isValid(text), text);
            assertFalse(format.isValid(octets, 0, octets.length), text);
        }
    }

    @Test
    void theValueFunctionIsCalledOnceForATextReadAndNeverForOneRefused() {
        int[] calls = {0};
        BytesValue<String> hex = (octets, from, to) -> {
            calls[0]++;
            return java.util.HexFormat.of().formatHex(octets, from, to);
        };
        assertEquals("4d616e", BytesFormat.STANDARD.readValue("TWFu", hex));
        assertEquals(1, calls[0]);
        assertThrows(BytesSyntaxException.class, () -> BytesFormat.STANDARD.readValue("TW$u", hex));
        assertEquals(Optional.empty(), BytesFormat.STANDARD.tryReadValue("TW$u", hex));
        assertEquals(1, calls[0]);
        assertEquals("the value function answered null", assertThrows(NullPointerException.class,
                () -> BytesFormat.STANDARD.readValue("TWFu", (octets, from, to) -> null)).getMessage());
        assertEquals("the value function answered null", assertThrows(NullPointerException.class,
                () -> BytesFormat.STANDARD.tryReadValue("TWFu", (octets, from, to) -> null)).getMessage());
        assertThrows(NullPointerException.class, () -> BytesFormat.STANDARD.readValue("TWFu", null));
        byte[] first = BytesFormat.STANDARD.readBytes("TWFu");
        assertNotSame(first, BytesFormat.STANDARD.readBytes("TWFu"), "every read makes a new array");
    }

    @Test
    void aReadIntoTheCallersArrayJudgesTheRoomBeforeItWrites() {
        byte[] destination = new byte[4];
        Arrays.fill(destination, (byte) 7);
        assertThrows(IndexOutOfBoundsException.class, () -> BytesFormat.STANDARD.read(destination, 2, "TWFu"));
        assertArrayEquals(new byte[] {7, 7, 7, 7}, destination, "nothing is written");
        assertThrows(IndexOutOfBoundsException.class, () -> BytesFormat.STANDARD.tryRead(destination, 2, "TWFu"));
        assertEquals(4, BytesFormat.STANDARD.read(destination, 1, "TWFu"));
        assertArrayEquals(new byte[] {7, 0x4D, 0x61, 0x6E}, destination);
        assertEquals(OptionalInt.of(3), BytesFormat.STANDARD.tryRead(destination, 0, "xTWFuy", 1, 5));
        BytesFormat jws = BytesFormat.builder().encoding(BytesEncoding.BASE64URL).allowMissingPadding(true).build();
        String field = ":TWE:";
        byte[] octets = new byte[jws.count(field, 1, field.length() - 1)];
        assertEquals(2, jws.read(octets, 0, field, 1, field.length() - 1));
        assertArrayEquals(new byte[] {0x4D, 0x61}, octets);
        assertEquals(-1, BytesEncoding.BASE64URL.count(field, 1, field.length() - 1), "the encoding counts padded");
    }

    @Test
    void theBuilderStatesTheOptionsAndRefusesThoseThatAdmitNothing() {
        BytesFormat.Builder builder = BytesFormat.builder();
        assertSame(builder, builder.encoding(BytesEncoding.BASE32).length(5).minLength(1).maxLength(9));
        BytesFormat format = builder.build();
        assertEquals(BytesEncoding.BASE32, format.encoding());
        assertEquals(OptionalLong.of(5), format.length());
        assertEquals(1, format.minLength());
        assertEquals(9, format.maxLength());
        assertEquals(134_217_728, BytesFormat.builder().length(5).build().maxLength(), "with a length, no default");
        assertThrows(IllegalArgumentException.class, () -> BytesFormat.builder().encoding(BytesEncoding.BASE32)
                .allowMissingPadding(true).build());
        assertThrows(IllegalArgumentException.class, () -> BytesFormat.builder().encoding(BytesEncoding.BASE16)
                .allowMissingPadding(true).build());
        assertTrue(BytesFormat.builder().encoding(BytesEncoding.BASE64URL).allowMissingPadding(true).build()
                .allowMissingPadding());
        assertThrows(IllegalArgumentException.class, () -> BytesFormat.builder().minLength(5).maxLength(4).build());
        assertThrows(IllegalArgumentException.class, () -> BytesFormat.builder().minLength(16_777_217).build());
        assertThrows(IllegalArgumentException.class, () -> BytesFormat.builder().length(3).minLength(4).build());
        assertThrows(IllegalArgumentException.class, () -> BytesFormat.builder().length(5).maxLength(4).build());
        assertThrows(IllegalArgumentException.class, () -> BytesFormat.builder().maxLength(-1).build());
        assertThrows(IllegalArgumentException.class, () -> BytesFormat.builder().maxLength(134_217_729).build());
        assertThrows(NullPointerException.class, () -> BytesFormat.builder().encoding(null));
        assertThrows(NullPointerException.class, () -> BytesFormat.builder().readRefusal(null));
        assertThrows(NullPointerException.class, () -> BytesFormat.builder().writeRefusal(null));
    }

    @Test
    void everyArgumentIsChecked() {
        BytesFormat format = BytesFormat.STANDARD;
        assertEquals("text", assertThrows(NullPointerException.class, () -> format.readBytes((String) null))
                .getMessage());
        assertEquals("text", assertThrows(NullPointerException.class, () -> format.readString((String) null))
                .getMessage());
        assertEquals("sink", assertThrows(NullPointerException.class, () -> format.write(null, new byte[1]))
                .getMessage());
        assertEquals("octets", assertThrows(NullPointerException.class,
                () -> format.write(new StringBuilder(), (byte[]) null)).getMessage());
        assertEquals("text", assertThrows(NullPointerException.class,
                () -> format.write(new StringBuilder(), (String) null)).getMessage());
        assertEquals("destination", assertThrows(NullPointerException.class,
                () -> format.write(null, 0, new byte[1], 0, 1)).getMessage());
        assertEquals("destination", assertThrows(NullPointerException.class, () -> format.read(null, 0, "TWFu"))
                .getMessage());
        assertThrows(IndexOutOfBoundsException.class, () -> format.readBytes("TWFu", 1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> format.write(new StringBuilder(), new byte[4], 3, 5));
        assertThrows(IndexOutOfBoundsException.class, () -> format.write(new byte[3], 0, new byte[3], 0, 3));
        assertThrows(IndexOutOfBoundsException.class, () -> format.write(new byte[8], -1, new byte[3], 0, 3));
        assertThrows(IndexOutOfBoundsException.class, () -> format.isWritable(new byte[4], 3, 5));
    }

    /**
     * Every index a refusal is handed is into the text as it was given, counted from its start and not from the range:
     * over characters and octets, scanned and by the JDK's decoder, in a read, a read into the caller's array and a
     * write of a {@code String}.
     */
    @Test
    void everyIndexIsIntoTheTextAsGiven() {
        List<String> handed = new ArrayList<>();
        ReadRefusal reading = new ReadRefusal() {
            @Override
            public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                    int index) {
                handed.add(reason + " " + index);
                return Readings.ANSWERED;
            }

            @Override
            public RuntimeException length(CharSequence text, int from, int to, BytesFormat format,
                    Constraint constraint, long count, long bound) {
                throw new AssertionError(constraint);
            }
        };
        WriteRefusal writing = new WriteRefusal() {
            @Override
            public RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason, int index) {
                handed.add(reason + " " + index);
                return Readings.ANSWERED;
            }

            @Override
            public RuntimeException length(BytesFormat format, Constraint constraint, long count, long bound) {
                throw new AssertionError(constraint);
            }
        };
        BytesFormat format = BytesFormat.builder().readRefusal(reading).writeRefusal(writing).build();
        // A short text is scanned; one of 24 characters or more in a String is the JDK's, and of 64 octets or more.
        for (String refused : List.of("TW$u", "A".repeat(60) + "TW$u", "A".repeat(96) + "TW$u")) {
            int at = refused.indexOf('$');
            String buffer = "xyz~" + refused + "!";
            int from = 4;
            int to = from + refused.length();
            byte[] octets = buffer.getBytes(StandardCharsets.US_ASCII);
            byte[] destination = new byte[refused.length()];
            handed.clear();
            for (Runnable read : List.<Runnable>of(
                    () -> format.readBytes(buffer, from, to),
                    () -> format.readBytes(new StringBuilder(buffer), from, to),
                    () -> format.readBytes(CharBuffer.wrap(buffer), from, to),
                    () -> format.readBytes(octets, from, to),
                    () -> format.readString(buffer, from, to),
                    () -> format.readValue(octets, from, to, (o, f, t) -> "never"),
                    () -> format.read(destination, 0, buffer, from, to),
                    () -> format.read(destination, 0, octets, from, to))) {
                assertSame(Readings.ANSWERED, assertThrows(RuntimeException.class, read::run));
            }
            assertEquals(Collections.nCopies(8, "CHARACTER " + (from + at)), handed, refused);
            handed.clear();
            assertSame(Readings.ANSWERED, assertThrows(RuntimeException.class,
                    () -> format.write(new StringBuilder(), refused)));
            assertEquals(List.of("CHARACTER " + at), handed, "a write of a String is indexed from its start");
        }
    }

    /**
     * An accessor answers the option as it holds in the format: a bound with a default answers the default where it
     * was not given, and an exact length, whose absence is no restriction, is empty where it was not set. An exact
     * length changes neither bound.
     */
    @Test
    void anAccessorAnswersEachOptionAsItHolds() {
        BytesFormat standard = BytesFormat.STANDARD;
        assertEquals(List.of(0L, 16_777_216L), List.of(standard.minLength(), standard.maxLength()));
        assertEquals(OptionalLong.empty(), standard.length());
        assertEquals(BytesEncoding.BASE64, standard.encoding());
        assertFalse(standard.allowMissingPadding());
        BytesFormat exact = BytesFormat.builder().length(32).build();
        assertEquals(OptionalLong.of(32), exact.length());
        assertEquals(List.of(0L, 134_217_728L), List.of(exact.minLength(), exact.maxLength()));
        BytesFormat within = BytesFormat.builder().minLength(8).maxLength(64).length(32).build();
        assertEquals(List.of(8L, 64L), List.of(within.minLength(), within.maxLength()));
        assertEquals(OptionalLong.of(32), within.length());
        assertEquals(134_217_728, BytesFormat.builder().maxLength(134_217_728).build().maxLength());
    }

    /**
     * The ceiling is the largest {@code maxLength} the builder takes, in every encoding and whatever the other options:
     * the builder takes it for each option and refuses one more, and it is the {@code maxLength} a format with an exact
     * length and no maximum answers (ltr8-io/ltr8-bytes#58). A text past it is held in {@code MaximumLengthTest}.
     */
    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void theCeilingIsTheLargestMaxLengthTheBuilderTakes(BytesEncoding encoding) {
        long ceiling = 134_217_728;
        List<BytesFormat.Builder> builders = new ArrayList<>(List.of(BytesFormat.builder().encoding(encoding),
                BytesFormat.builder().encoding(encoding).maxLength(10),
                BytesFormat.builder().encoding(encoding).minLength(3).length(5)));
        if (encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL) {
            builders.add(BytesFormat.builder().encoding(encoding).allowMissingPadding(true));
        }
        for (BytesFormat.Builder builder : builders) {
            assertEquals(ceiling, builder.build().maxLengthCeiling());
        }
        BytesFormat at = BytesFormat.builder().encoding(encoding).maxLength(ceiling).build();
        assertEquals(at.maxLengthCeiling(), at.maxLength());
        assertEquals(ceiling, BytesFormat.builder().encoding(encoding).minLength(ceiling).maxLength(ceiling).build()
                .minLength());
        BytesFormat exact = BytesFormat.builder().encoding(encoding).length(ceiling).build();
        assertEquals(OptionalLong.of(exact.maxLengthCeiling()), exact.length());
        assertEquals(exact.maxLengthCeiling(), exact.maxLength(), "with a length and no maximum, the ceiling");
        long more = at.maxLengthCeiling() + 1;
        for (String option : List.of("maxLength", "minLength", "length")) {
            BytesFormat.Builder builder = BytesFormat.builder().encoding(encoding);
            switch (option) {
                case "maxLength" -> builder.maxLength(more);
                case "minLength" -> builder.minLength(more);
                default -> builder.length(more);
            }
            assertEquals(option + " is " + more + ", and it is " + ceiling + " at most",
                    assertThrows(IllegalArgumentException.class, builder::build).getMessage());
        }
    }

    /** The accessor a constraint names answers the bound its refusal is handed, of each constraint, read and written. */
    @Test
    void theAccessorAConstraintNamesIsTheBoundItsRefusalIsHanded() {
        BytesFormat format = BytesFormat.builder().encoding(BytesEncoding.BASE16).minLength(2).length(4).maxLength(6)
                .build();
        for (int count : new int[] {1, 3, 5, 7}) {
            byte[] octets = new byte[count];
            BytesConstraintException read = assertThrows(BytesConstraintException.class,
                    () -> format.readBytes(HexFormat.of().formatHex(octets)));
            BytesConstraintException written = assertThrows(BytesConstraintException.class,
                    () -> format.write(new StringBuilder(), octets));
            for (BytesConstraintException e : List.of(read, written)) {
                long accessor = switch (e.constraint()) {
                    case MIN_LENGTH -> format.minLength();
                    case MAX_LENGTH -> format.maxLength();
                    case LENGTH -> format.length().orElseThrow();
                };
                assertEquals(accessor, e.bound(), count + " " + e.constraint());
            }
        }
        assertEquals(Constraint.MIN_LENGTH, assertThrows(BytesConstraintException.class,
                () -> format.readBytes("00")).constraint());
        assertEquals(Constraint.LENGTH, assertThrows(BytesConstraintException.class,
                () -> format.readBytes("000000")).constraint());
        assertEquals(Constraint.MAX_LENGTH, assertThrows(BytesConstraintException.class,
                () -> format.readBytes("00000000000000")).constraint());
        // The default bound, with no option given, is what its accessor answers too.
        byte[] past = new byte[16_777_217];
        assertEquals(BytesFormat.STANDARD.maxLength(), assertThrows(BytesConstraintException.class,
                () -> BytesFormat.STANDARD.write(new StringBuilder(), past)).bound());
    }

    /** A format rebuilt from its accessors reads and writes as it does, whatever options it was given. */
    @Test
    void aFormatRebuildsExactlyFromItsAccessors() {
        Random random = new Random(31);
        for (int n = 0; n < 500; n++) {
            BytesFormat.Builder builder = BytesFormat.builder().encoding(BytesEncoding.BASE16);
            long exact = random.nextInt(8);
            boolean hasExact = random.nextBoolean();
            if (hasExact) {
                builder.length(exact);
            }
            if (random.nextBoolean()) {
                builder.minLength(random.nextInt(hasExact ? (int) exact + 1 : 8));
            }
            if (random.nextBoolean()) {
                builder.maxLength(hasExact ? exact + random.nextInt(4) : 8 + random.nextInt(4));
            }
            BytesFormat format = builder.build();
            BytesFormat.Builder again = BytesFormat.builder().encoding(format.encoding()).minLength(format.minLength())
                    .maxLength(format.maxLength());
            format.length().ifPresent(again::length);
            BytesFormat rebuilt = again.build();
            assertEquals(List.of(format.length(), format.minLength(), format.maxLength()),
                    List.of(rebuilt.length(), rebuilt.minLength(), rebuilt.maxLength()));
            for (int count = 0; count < 14; count++) {
                byte[] octets = new byte[count];
                assertEquals(Formats.refusedFor(format, octets), Formats.refusedFor(rebuilt, octets),
                        format + " " + count);
            }
        }
        BytesFormat large = BytesFormat.builder().length(16_777_217).build();
        BytesFormat rebuilt = BytesFormat.builder().length(large.length().getAsLong()).minLength(large.minLength())
                .maxLength(large.maxLength()).build();
        assertEquals(large.maxLength(), rebuilt.maxLength());
    }

    /**
     * The write rule: what a format reads, it writes, and the text written reads back to the same octets, of every
     * spelling a read admits, generated over each encoding and option.
     */
    @Test
    void whatAFormatReadsItWritesAndReadsBack() {
        Random random = new Random(29);
        int checked = 0;
        for (BytesEncoding encoding : BytesEncoding.values()) {
            List<BytesFormat> formats = new ArrayList<>(List.of(BytesFormat.builder().encoding(encoding).build(),
                    BytesFormat.builder().encoding(encoding).minLength(3).maxLength(20).build(),
                    BytesFormat.builder().encoding(encoding).length(7).build()));
            if (encoding.quantum == 4) {
                formats.add(BytesFormat.builder().encoding(encoding).allowMissingPadding(true).build());
                formats.add(BytesFormat.builder().encoding(encoding).allowMissingPadding(true).length(7).build());
            }
            for (BytesFormat format : formats) {
                for (int n = 0; n < 400; n++) {
                    byte[] octets = new byte[random.nextInt(24)];
                    random.nextBytes(octets);
                    String text = spelled(encoding, Formats.text(encoding, octets), random);
                    Optional<byte[]> read = format.tryReadBytes(text);
                    if (read.isEmpty()) {
                        continue;
                    }
                    assertTrue(format.isWritable(read.get()), text);
                    assertTrue(format.isWritable(text), text);
                    StringBuilder sink = new StringBuilder();
                    format.write(sink, read.get());
                    assertArrayEquals(read.get(), format.readBytes(sink), text + " written " + sink);
                    sink.setLength(0);
                    format.write(sink, text);
                    assertEquals(text, sink.toString());
                    checked++;
                }
            }
        }
        assertTrue(checked > 2_000, checked + " checked");
    }

    /**
     * Another spelling of {@code text} that a read may admit: its padding left off, or a final character's spare bits set.
     * 
     */
    private static String spelled(BytesEncoding encoding, String text, Random random) {
        return switch (random.nextInt(3)) {
            case 0 -> text;
            case 1 -> text.replace("=", "");
            default -> {
                int last = text.replace("=", "").length() - 1;
                if (last < 0 || encoding == BytesEncoding.BASE16) {
                    yield text;
                }
                char c = text.charAt(last);
                char next = c == 'z' ? 'y' : c == 'Z' ? 'Y' : c == '7' ? '6' : c == '9' ? '8' : (char) (c + 1);
                yield text.substring(0, last) + next + text.substring(last + 1);
            }
        };
    }

    /** {@code isWritable} of a text answers whether the write of it succeeds, over random texts of each encoding. */
    @Test
    void isWritableOfATextIsWhetherItsWriteSucceeds() {
        Random random = new Random(37);
        String pool = "AQgw09+/-_=$ \u00e9TWFu";
        for (BytesEncoding encoding : BytesEncoding.values()) {
            for (BytesFormat format : List.of(BytesFormat.builder().encoding(encoding).build(),
                    BytesFormat.builder().encoding(encoding).minLength(1).maxLength(6).build())) {
                for (int n = 0; n < 3_000; n++) {
                    StringBuilder text = new StringBuilder();
                    for (int k = random.nextInt(14); k > 0; k--) {
                        text.append(pool.charAt(random.nextInt(pool.length())));
                    }
                    String written = text.toString();
                    boolean wrote;
                    try {
                        format.write(new StringBuilder(), written);
                        wrote = true;
                    } catch (BytesParserException e) {
                        wrote = false;
                    }
                    assertEquals(wrote, format.isWritable(written), encoding + " " + written);
                }
            }
        }
    }

    /**
     * A read's refusal is handed the very sequence the read was given, the same reference, with the range, by each
     * method; a read of octets hands a view of the caller's whole array, each character the octet of its value.
     */
    @Test
    void aReadsRefusalIsHandedTheVerySequence() {
        List<Object> handed = new ArrayList<>();
        ReadRefusal recording = new ReadRefusal() {
            @Override
            public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                    int index) {
                handed.addAll(List.of(text, from, to));
                return Readings.ANSWERED;
            }

            @Override
            public RuntimeException length(CharSequence text, int from, int to, BytesFormat format,
                    Constraint constraint, long count, long bound) {
                handed.addAll(List.of(text, from, to));
                return Readings.ANSWERED;
            }
        };
        BytesFormat format = BytesFormat.builder().maxLength(48).readRefusal(recording).build();
        // Scanned and refused for a character, refused for the count, and the JDK's path refused for a character.
        for (String refused : List.of("TW$u", "A".repeat(80), "A".repeat(60) + "TW$u")) {
            String buffer = "~~" + refused + "~";
            int to = 2 + refused.length();
            for (CharSequence sequence : List.of(buffer, new StringBuilder(buffer), CharBuffer.wrap(buffer))) {
                for (Runnable read : List.<Runnable>of(() -> format.readBytes(sequence, 2, to),
                        () -> format.readString(sequence, 2, to), () -> format.read(new byte[64], 0, sequence, 2, to),
                        () -> format.readValue(sequence, 2, to, (o, f, t) -> "never"))) {
                    handed.clear();
                    assertSame(Readings.ANSWERED, assertThrows(RuntimeException.class, read::run));
                    assertSame(sequence, handed.get(0), refused);
                    assertEquals(List.of(2, to), handed.subList(1, 3), refused);
                }
            }
            byte[] octets = buffer.getBytes(StandardCharsets.US_ASCII);
            handed.clear();
            assertSame(Readings.ANSWERED, assertThrows(RuntimeException.class, () -> format.readBytes(octets, 2, to)));
            CharSequence view = (CharSequence) handed.get(0);
            assertEquals(List.of(2, to), handed.subList(1, 3));
            assertEquals(buffer, view.toString(), "a view of the whole array");
            assertEquals(octets.length, view.length());
        }
    }

    /**
     * The library's refusal of a count says what was counted. A write of octets says the octets it was to write; a
     * write of a {@code String}, as a read, the octets its text's code points hold, since nothing would be written.
     * Each constraint's message is held exactly, for each write of octets, for a write of a {@code String} and for a
     * read.
     */
    @Test
    void eachWritesLengthMessageSaysWhatWasCounted() {
        BytesFormat least = BytesFormat.builder().encoding(BytesEncoding.BASE16).minLength(4).build();
        BytesFormat most = BytesFormat.builder().encoding(BytesEncoding.BASE16).maxLength(1).build();
        BytesFormat exact = BytesFormat.builder().encoding(BytesEncoding.BASE16).length(4).build();
        List<Object[]> cases = List.of(
                new Object[] {least, "are fewer than minLength 4"},
                new Object[] {most, "are more than maxLength 1"},
                new Object[] {exact, "are not length 4"});
        for (Object[] c : cases) {
            BytesFormat format = (BytesFormat) c[0];
            String said = (String) c[1];
            assertEquals("2 octets to write " + said, assertThrows(BytesConstraintException.class,
                    () -> format.write(new StringBuilder(), new byte[2])).getMessage(), said);
            assertEquals("2 octets to write " + said, assertThrows(BytesConstraintException.class,
                    () -> format.write(new StringBuilder(), new byte[4], 1, 3)).getMessage(), said);
            assertEquals("2 octets to write " + said, assertThrows(BytesConstraintException.class,
                    () -> format.write(new byte[8], 0, new byte[2], 0, 2)).getMessage(), said);
            assertEquals("2 octets by the text's code points " + said, assertThrows(BytesConstraintException.class,
                    () -> format.write(new StringBuilder(), "0102")).getMessage(), said);
            assertEquals("2 octets by the text's code points " + said, assertThrows(BytesConstraintException.class,
                    () -> format.readBytes("0102")).getMessage(), said);
        }
        // The count of a String is of its code points, whether or not it is of the encoding: nothing is written.
        assertEquals("2 octets by the text's code points are fewer than minLength 4",
                assertThrows(BytesConstraintException.class, () -> BytesFormat.builder().minLength(4).build()
                        .write(new StringBuilder(), "AA\u00e9=")).getMessage());
    }
}
