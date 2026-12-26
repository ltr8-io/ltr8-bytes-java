package io.ltr8.bytes;

import java.util.function.IntSupplier;

/**
 * Formats the tests build with a refusal of their own, over the options of a format they hold, and the answer of a
 * read into the caller's array whose refusal a test records: -1 where it refused, as a caller reading no exception
 * would have it.
 */
final class Readings {

    /** What a test's refusal answers once it has recorded what it was handed: made once, of no stack trace. */
    static final RuntimeException ANSWERED = new RuntimeException("answered", null, false, false) {
    };

    private Readings() {
    }

    /** A format of {@code format}'s encoding and options, refusing a read with {@code refusal}. */
    static BytesFormat refusing(BytesFormat format, ReadRefusal refusal) {
        BytesFormat.Builder builder = BytesFormat.builder().encoding(format.encoding());
        options(builder, format);
        return builder.allowMissingPadding(format.allowMissingPadding()).readRefusal(refusal).build();
    }

    /** A format of {@code format}'s encoding and options, refusing a write with {@code refusal}. */
    static BytesFormat writing(BytesFormat format, WriteRefusal refusal) {
        BytesFormat.Builder builder = BytesFormat.builder().encoding(format.encoding());
        options(builder, format);
        return builder.allowMissingPadding(format.allowMissingPadding()).writeRefusal(refusal).build();
    }

    /**
     * Gives {@code builder} the bounds that hold in {@code format}: its exact length alone where it has one, which is
     * then both its least and its most, else its least and its most. Where an exact length was given beside a bound,
     * the format built names the exact length where the other named the bound.
     */
    private static void options(BytesFormat.Builder builder, BytesFormat format) {
        if (format.length().isPresent()) {
            builder.length(format.length().getAsLong());
        } else {
            builder.minLength(format.minLength()).maxLength(format.maxLength());
        }
    }

    /** What {@code read} answers, or -1 where its refusal answered {@link #ANSWERED}. */
    static int ended(IntSupplier read) {
        try {
            return read.getAsInt();
        } catch (RuntimeException e) {
            if (e != ANSWERED) {
                throw e;
            }
            return -1;
        }
    }
}
