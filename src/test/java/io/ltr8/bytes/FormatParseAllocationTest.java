package io.ltr8.bytes;

import static io.ltr8.bytes.AllocationProbe.sink;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesFormat.WriteRefusal;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * What a format's reads and writes allocate, beyond what the parser's reads do, which {@link BytesParseAllocationTest}
 * holds: the text as given, the read into the caller's array, its quiet form, a refusal that answers an exception the
 * caller holds, and the writes. The README's table states these figures, and this test holds each.
 */
class FormatParseAllocationTest {

    /** A SHA-256 digest's 32 octets. */
    private static final byte[] OCTETS = new byte[32];

    static {
        for (int i = 0; i < OCTETS.length; i++) {
            OCTETS[i] = (byte) (i * 37 + 11);
        }
    }

    /** An exception made once, of no stack trace, which a refusal answers, so that a refusal allocates nothing. */
    static final RuntimeException HELD = new RuntimeException("refused", null, false, false) {
    };

    private static final ReadRefusal HOLDING = new ReadRefusal() {
        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                int index) {
            return HELD;
        }

        @Override
        public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint,
                long count, long bound) {
            return HELD;
        }
    };

    private static final WriteRefusal WRITE_HOLDING = new WriteRefusal() {
        @Override
        public RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason, int index) {
            return HELD;
        }

        @Override
        public RuntimeException length(BytesFormat format, Constraint constraint, long count, long bound) {
            return HELD;
        }
    };

    @BeforeAll
    static void measurable() {
        assumeTrue(AllocationProbe.supported(), "needs HotSpot's per-thread allocation counter");
    }

    @ParameterizedTest
    @EnumSource(BytesEncoding.class)
    void eachEncoding(BytesEncoding encoding) {
        boolean copied = encoding == BytesEncoding.BASE64 || encoding == BytesEncoding.BASE64URL;
        BytesFormat format = BytesFormat.builder().encoding(encoding).build();
        BytesFormat holding = BytesFormat.builder().encoding(encoding).readRefusal(HOLDING)
                .writeRefusal(WRITE_HOLDING).build();
        BytesFormat sixteen = BytesFormat.builder().encoding(encoding).length(16).readRefusal(HOLDING)
                .writeRefusal(WRITE_HOLDING).build();
        StringBuilder written = new StringBuilder();
        format.write(written, OCTETS);
        String text = written.toString();
        String buffer = "x=" + text + ";";
        int from = 2;
        int to = from + text.length();
        CharBuffer chars = CharBuffer.wrap(text);
        String refused = "$" + text.substring(1);
        CharBuffer refusedChars = CharBuffer.wrap(refused);
        String wrongLength = text.substring(1);
        byte[] ascii = buffer.getBytes(StandardCharsets.ISO_8859_1);
        byte[] destination = new byte[OCTETS.length + 3];
        byte[] room = new byte[text.length() + 3];
        StringBuilder appended = new StringBuilder(4 * text.length());

        AllocationProbe.Ledger ledger = new AllocationProbe.Ledger("format, " + encoding + ", 32 octets, "
                + text.length() + " characters");
        Runnable octets = () -> sink = new byte[OCTETS.length];
        ledger.noneBeyond("readBytes, a CharBuffer", () -> sink = format.readBytes(chars), octets);
        ledger.none("readString, a whole String", () -> sink = format.readString(text));
        ledger.beyondAtMost("readString, a range of a String", () -> sink = format.readString(buffer, from, to),
                () -> sink = buffer.substring(from, to), 0);
        ledger.beyondAtMost("readString, octets", () -> sink = format.readString(ascii, from, to),
                () -> sink = new String(ascii, from, to - from, StandardCharsets.ISO_8859_1), 0);
        ledger.none("isValid", () -> sink = format.isValid(text));
        if (copied) {
            ledger.atMost("read into the caller's array, a whole String", () -> sink = format.read(destination, 3,
                    text), 112);
        } else {
            ledger.none("read into the caller's array, a whole String", () -> sink = format.read(destination, 3,
                    text));
        }
        ledger.none("read into the caller's array, a CharBuffer", () -> sink = format.read(destination, 3, chars));
        ledger.none("read into the caller's array, octets", () -> sink = format.read(destination, 3, ascii, from,
                to));
        ledger.atMost("tryRead into the caller's array, octets: the OptionalInt", () -> sink = format.tryRead(
                destination, 3, ascii, from, to), 24);
        ledger.none("tryRead into the caller's array refused, the length", () -> sink = format.tryRead(destination,
                3, wrongLength));
        ledger.none("tryRead into the caller's array refused, a character, a CharBuffer",
                () -> sink = format.tryRead(destination, 3, refusedChars));

        ledger.none("a held refusal, readBytes refused, the length", held(() -> holding.readBytes(wrongLength)));
        ledger.atMost("a held refusal, readBytes refused, a character, a CharBuffer: the array",
                held(() -> holding.readBytes(refusedChars)), 48);
        ledger.none("a held refusal, readString refused, a character", held(() -> holding.readString(refused)));
        ledger.none("a held refusal, length(16), readBytes refused", held(() -> sixteen.readBytes(text)));
        ledger.none("a held refusal, read into the caller's array refused, a CharBuffer",
                held(() -> holding.read(destination, 3, refusedChars)));

        ledger.atMost("write to a StringBuilder with room", () -> {
            appended.setLength(0);
            format.write(appended, OCTETS);
        }, encoding == BytesEncoding.BASE16 ? 104 : encoding == BytesEncoding.BASE32 ? 192 : 152);
        ledger.none("write a String to a StringBuilder with room", () -> {
            appended.setLength(0);
            format.write(appended, text);
        });
        ledger.none("write into the caller's array from index 0, all of the octets", () -> sink = format.write(room,
                0, OCTETS, 0, OCTETS.length));
        ledger.none("a held refusal, write refused, length(16)", held(() -> sixteen.write(appended, OCTETS)));
        ledger.none("a held refusal, write by parts refused, length(16)",
                held(() -> sixteen.write(appended, OCTETS, 0, OCTETS.length)));
        ledger.none("a held refusal, write into the caller's array refused, length(16)",
                held(() -> sixteen.write(room, 0, OCTETS, 0, OCTETS.length)));
        ledger.none("a held refusal, write of a String refused, its count, length(16)",
                held(() -> sixteen.write(appended, text)));
        ledger.none("a held refusal, write of a String refused, a character",
                held(() -> holding.write(appended, refused)));
        ledger.none("isWritable", () -> sink = sixteen.isWritable(OCTETS));
        ledger.none("isWritable of a text", () -> sink = sixteen.isWritable(text));
        ledger.none("isWritable of a text refused, a character", () -> sink = holding.isWritable(refused));
    }

    /** {@code call}, its refusal of {@link #HELD} caught; made once, so that a measured call makes no lambda. */
    static Runnable held(Runnable call) {
        return () -> {
            try {
                call.run();
            } catch (RuntimeException e) {
                if (e != HELD) {
                    throw e;
                }
            }
        };
    }
}
