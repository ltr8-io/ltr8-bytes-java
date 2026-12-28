package io.ltr8.bytes;

import io.ltr8.bytes.BytesConstraintException.Constraint;
import io.ltr8.bytes.BytesFormat.ReadRefusal;
import io.ltr8.bytes.BytesFormat.WriteRefusal;
import io.ltr8.bytes.BytesSyntaxException.Reason;
import io.ltr8.vectors.HubSuite;
import io.ltr8.vectors.HubSuite.Case;
import io.ltr8.vectors.HubSuite.Refusal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/**
 * An answer of the library as the suite's runner judges it, and the one comparison every answer passes through. A
 * read or a write answers a value, or a refusal of a kind, named, with an index into the case's own text or a length's
 * count and bound. The answer the case states is built from the case alone ({@link #read}, {@link #write},
 * {@link #refusal}), with the bound of a length by the contract's rule ({@link #bound}), and compared whole with the
 * answer the library gave, through its exceptions or through a caller's refusals ({@link Answering}), by
 * {@link #same}.
 *
 * <p>The runner counts what it compares, case by case and over the whole suite, so that a comparison left out is a
 * fault of the reader and not a pass: {@link #judged} wraps each case, and {@link Tally} holds the suite's totals,
 * which the suite's test holds to their figures at the pin.
 */
final class HubAnswers {

    /** What a sink holds before a write, which a refused write leaves as it was. */
    static final String BEFORE = "ab";
    /** Where a write into a {@code byte[]} begins, after octets it must leave alone. */
    static final int AT = 3;
    /** The byte a destination is filled with, which a write leaves alone outside the text it answers. */
    private static final byte UNWRITTEN = '#';

    /** The default of {@code max_length}, where neither it nor {@code length} is set: 16 MiB of octets. */
    static final long DEFAULT_MAX_LENGTH = 16_777_216;
    /** The most any option admits, and {@code max_length} where {@code length} is set and it is not: 128 MiB. */
    static final long GREATEST_LENGTH = 134_217_728;

    private HubAnswers() {
    }

    /**
     * The kinds of an answer that is no value: the syntax refusal, of a reason and an index; the constraint refusal,
     * of a constraint, a count and a bound; a refusal that says no more than that the text is refused, as a
     * {@code tryRead} answers; and an exception the contract does not name.
     */
    enum Kind { SYNTAX, CONSTRAINT, REFUSED, RAISED }

    /**
     * What one entry point answered: a value, the octets read in lower-case base16, a text read or a text written, of
     * no kind; or a refusal of a kind, with its reason or constraint, its index in the case's units, and a length's
     * count and bound. Two answers are the same exactly where every part is.
     */
    record Answer(String value, Kind kind, String name, Integer index, Long count, Long bound) {

        /** The answer that refuses nothing and answers no more than whether: the verdict of a quiet read. */
        static final Answer REFUSED = new Answer(null, Kind.REFUSED, null, null, null, null);

        static Answer value(String value) {
            return new Answer(Objects.requireNonNull(value, "value"), null, null, null, null, null);
        }

        static Answer syntax(String reason, Integer index) {
            return new Answer(null, Kind.SYNTAX, Objects.requireNonNull(reason, "reason"), index, null, null);
        }

        /** A constraint refusal, named as the port names it, with its count and its bound; null where none is held. */
        static Answer constraint(String constraint, Long count, Long bound) {
            return new Answer(null, Kind.CONSTRAINT, Objects.requireNonNull(constraint, "constraint"), null, count,
                    bound);
        }

        static Answer raised(Throwable e) {
            return new Answer(null, Kind.RAISED, String.valueOf(e), null, null, null);
        }

        boolean isValue() {
            return kind == null;
        }

        /** What an entry point that answers only whether, or the value or nothing, gives for this answer. */
        Answer quiet() {
            return isValue() ? this : REFUSED;
        }

        /** This answer with {@code text} for its value, as an entry point that answers the text it read or wrote. */
        Answer as(String text) {
            return isValue() ? value(text) : this;
        }

        /** This refusal with its index taken to the case's units by {@code units}. */
        private Answer counted(IntUnaryOperator units) {
            return index == null ? this : new Answer(value, kind, name, units.applyAsInt(index), count, bound);
        }

        @Override
        public String toString() {
            if (isValue()) {
                return HubSuite.show(value);
            }
            return switch (kind) {
                case REFUSED -> "a refusal";
                case RAISED -> "raised " + name;
                case SYNTAX -> "the syntax refusal " + name + (index == null ? "" : " at " + index);
                case CONSTRAINT -> "the constraint refusal " + name + (count == null ? "" : " of the count " + count)
                        + (bound == null ? "" : " and the bound " + bound);
            };
        }
    }

    // The answers a case states

    /** The answer the case states of a read of its text or its octets: the octets read, or its refusal. */
    static Answer read(Case c) {
        return c.accepted() != null ? Answer.value((String) c.accepted()) : refusal(c);
    }

    /** The answer of a count of the octets {@code read} answers, as a count's text. */
    static Answer counted(Answer read) {
        return Answer.value(String.valueOf(read.value().length() / 2));
    }

    /** The answer the case states of a write of its {@code value}: the text written, or its refusal. */
    static Answer write(Case c) {
        return c.written() != null ? Answer.value(c.written()) : refusal(c);
    }

    /**
     * The refusal the case states: its reason and index, or its constraint, named as the port names it, with its count
     * and the bound the contract's A refusal's figures gives it.
     */
    static Answer refusal(Case c) {
        Refusal refused = c.refused();
        if (refused.reason() != null) {
            return Answer.syntax(refused.reason(), refused.index());
        }
        return Answer.constraint(refused.constraint().toUpperCase(Locale.ROOT), refused.count(),
                bound(c.options(), refused.constraint()));
    }

    /**
     * The figure a length is held to under {@code options}: the option the constraint names, as the case sets it; and
     * where it sets no {@code max_length}, 128 MiB beside a {@code length} and 16 MiB beside none. The other two have no
     * default, and a case refused for one sets it.
     */
    static long bound(Map<String, Object> options, String constraint) {
        Object set = options == null ? null : options.get(constraint);
        if (set != null) {
            return HubSuite.longValue(set);
        }
        if (!constraint.equals("max_length")) {
            throw new IllegalArgumentException("fault of the reader: " + constraint + " is unset and has no default");
        }
        return options != null && options.containsKey("length") ? GREATEST_LENGTH : DEFAULT_MAX_LENGTH;
    }

    // The answers the library gives

    /** Thrown by a caller's refusal of {@link Answering}, holding what it was handed as an answer. */
    static final class Answered extends RuntimeException {
        final Answer answer;

        Answered(Answer answer) {
            super(null, null, false, false);
            this.answer = answer;
        }
    }

    /**
     * What {@code call} answered: its value, or its refusal, by the library's exception or by a caller's refusal of
     * {@link Answering}, with an index taken to the case's units by {@code units}. Anything else it throws, and an index
     * {@code units} cannot take, as one inside a character, is raised.
     */
    static Answer answer(Supplier<String> call, IntUnaryOperator units) {
        Answer raw;
        try {
            return Answer.value(call.get());
        } catch (Answered e) {
            raw = e.answer;
        } catch (BytesSyntaxException e) {
            raw = Answer.syntax(e.reason().name(), e.index() < 0 ? null : e.index());
        } catch (BytesConstraintException e) {
            raw = Answer.constraint(e.constraint().name(), e.count(), e.bound());
        } catch (RuntimeException e) {
            return Answer.raised(e);
        }
        try {
            return raw.counted(units);
        } catch (RuntimeException e) {
            return Answer.raised(e);
        }
    }

    /** What a quiet read answered: its value, or that it refused; anything it throws is raised. */
    static Answer quietly(Supplier<Optional<String>> call) {
        try {
            return call.get().map(Answer::value).orElse(Answer.REFUSED);
        } catch (RuntimeException e) {
            return Answer.raised(e);
        }
    }

    /**
     * A caller's read and write refusal, which answers, as an {@link Answered}, the kind of refusal it is and what it is
     * handed: the reason and the index, or the constraint, the count and the bound. A refusal handed another format than
     * the one built with it answers that, which no case states.
     */
    static final class Answering implements ReadRefusal, WriteRefusal {

        private BytesFormat format;

        /** The format built with this refusal, the one each call must be handed. */
        void built(BytesFormat format) {
            this.format = format;
        }

        private Answered answered(BytesFormat handed, Answer answer) {
            return new Answered(handed == format && handed != null ? answer
                    : Answer.raised(new IllegalStateException("the refusal was handed another format")));
        }

        @Override
        public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
                int index) {
            return answered(format, Answer.syntax(reason.name(), index < 0 ? null : index));
        }

        @Override
        public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint,
                long count, long bound) {
            return answered(format, Answer.constraint(constraint.name(), count, bound));
        }

        @Override
        public RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason, int index) {
            return answered(format, Answer.syntax(reason.name(), index < 0 ? null : index));
        }

        @Override
        public RuntimeException length(BytesFormat format, Constraint constraint, long count, long bound) {
            return answered(format, Answer.constraint(constraint.name(), count, bound));
        }
    }

    // Comparing

    /**
     * Holds {@code actual} to {@code expected}, whole: the verdict, the kind, the reason or the constraint, the index,
     * the count, the bound and the value. An expected refusal for a length with no count or no bound is a fault of the
     * reader, which forgot to state it. Each comparison is counted, and each of an expected count.
     */
    static void same(String name, Answer expected, Answer actual, List<String> differences) {
        Tally.answers++;
        if (expected.kind() == Kind.CONSTRAINT) {
            Tally.counts++;
            if (expected.count() == null || expected.bound() == null) {
                differences.add("fault of the reader: " + name + " is expected to give " + expected
                        + ", with no count or no bound");
            }
        }
        if (!expected.equals(actual)) {
            differences.add(name + " answered " + actual + ", expected " + expected);
        }
    }

    /** Holds the check of a read or a write to the verdict of {@code expected}: true exactly where it is a value. */
    static void check(String name, Answer expected, BooleanSupplier check, List<String> differences) {
        Tally.checks++;
        boolean answered;
        try {
            answered = check.getAsBoolean();
        } catch (RuntimeException e) {
            differences.add(name + " raised " + e + ", expected " + expected.isValue());
            return;
        }
        if (answered != expected.isValue()) {
            differences.add(name + " answered " + answered + ", expected " + expected.isValue() + ", for " + expected);
        }
    }

    /**
     * A write to a sink that holds {@link #BEFORE}: its answer is the text it appended, and a refused write that
     * appended anything differs.
     */
    static void write(String name, Answer expected, Consumer<StringBuilder> write, IntUnaryOperator units,
            List<String> differences) {
        StringBuilder sink = new StringBuilder(BEFORE);
        Answer answer = answer(() -> {
            write.accept(sink);
            return sink.toString().startsWith(BEFORE) ? sink.substring(BEFORE.length())
                    : "the sink's own text changed: " + sink;
        }, units);
        if (!answer.isValue() && !sink.toString().equals(BEFORE)) {
            differences.add(name + " refused, " + answer + ", and appended " + HubSuite.show(sink.toString()));
        }
        same(name, expected, answer, differences);
    }

    /**
     * A write into a {@code byte[]} with room for {@code room} octets from {@link #AT}, answering the index after them:
     * its answer is the ASCII text between, and a write that wrote outside it, or that refused and wrote anything,
     * differs.
     */
    static void into(String name, Answer expected, int room, ToIntFunction<byte[]> write, List<String> differences) {
        byte[] destination = new byte[AT + room + 8];
        Arrays.fill(destination, UNWRITTEN);
        int[] end = {-1};
        Answer answer = answer(() -> {
            end[0] = write.applyAsInt(destination);
            return new String(destination, AT, end[0] - AT, StandardCharsets.US_ASCII);
        }, index -> index);
        for (int i = 0; i < destination.length; i++) {
            if ((!answer.isValue() || i < AT || i >= end[0]) && destination[i] != UNWRITTEN) {
                differences.add(name + (answer.isValue() ? " wrote outside the text it answered, at " + i
                        : " refused, " + answer + ", and wrote into the destination, at " + i));
                break;
            }
        }
        same(name, expected, answer, differences);
    }

    // What the runner counts

    /**
     * The runner's own tallies: over the whole suite, the cases judged through {@link #judged}, the answers compared,
     * those of an expected count, the checks, and the texts refused for a length read again, written again or refused
     * again. The suite's test holds each to its figure at the pin.
     */
    static final class Tally {
        static int judged;
        static int answers;
        static int counts;
        static int checks;
        static int again;
        static int unread;

        private Tally() {
        }

        static void begin() {
            judged = 0;
            answers = 0;
            counts = 0;
            checks = 0;
            again = 0;
            unread = 0;
        }

        /** The tallies in the order {@link #begin} names them. */
        static List<Integer> all() {
            return List.of(judged, answers, counts, checks, again, unread);
        }
    }

    /** Tells that a text refused for a length gave a value when read again without the lengths, which is written. */
    static void again() {
        Tally.again++;
    }

    /**
     * Tells that a text refused for a length is refused when read again without the lengths, as {@code refusal} says, so
     * that it gives no value and no write is asked of it: only a syntax refusal can be one.
     */
    static void unread(Answer refusal) {
        if (Objects.requireNonNull(refusal, "refusal").kind() != Kind.SYNTAX) {
            throw new IllegalArgumentException("a text read again without its lengths is refused for its form alone, and"
                    + " not as " + refusal);
        }
        Tally.unread++;
    }

    /**
     * The sites a case's shape asks ({@link Entries}), each under the name of a format it is asked of: those of the
     * format of its options with the library's refusal and with a caller's, and of {@code STANDARD} for a base64 case
     * of no option. A text is asked at every site of a {@code CharSequence} and at every site of the octets of its
     * UTF-8, where it has them; octets at every site of a {@code byte[]}; a value at every write of octets. A text read
     * to octets, and a text refused for a length that read again gives octets ({@code written}), is also asked at every
     * write of them. A count is asked only where the case states its answer, of a text read to octets, or of a text
     * refused for a length that read again gives octets. A case that refuses its options asks nothing.
     */
    static Set<String> required(Case c, boolean written) {
        if (c.refused() != null && c.refused().options()) {
            return Set.of();
        }
        Set<String> sites = new TreeSet<>();
        if (c.value() != null) {
            sites.addAll(Entries.OF_VALUE);
        }
        if (c.input() != null) {
            sites.addAll(Entries.OF_TEXT);
            if (StandardCharsets.UTF_8.newEncoder().canEncode(c.input())) {
                sites.addAll(Entries.OF_OCTETS);
            }
        }
        if (c.octets() != null) {
            sites.addAll(Entries.OF_OCTETS);
        }
        if (c.accepted() != null || written) {
            sites.addAll(Entries.OF_VALUE);
        }
        if (c.accepted() == null) {
            sites.removeIf(site -> site.startsWith("count("));
        }
        if (written) {
            sites.add(c.octets() != null ? Entries.AGAIN_OF_OCTETS : Entries.AGAIN_OF_TEXT);
        }
        List<String> formats = c.options() == null && c.format().equals("base64")
                ? List.of("format", "answering", "STANDARD") : List.of("format", "answering");
        Set<String> required = new TreeSet<>();
        for (String format : formats) {
            for (String site : sites) {
                required.add(format + "." + site);
            }
        }
        return required;
    }

    /**
     * A case's judgement, with the reader's own faults of it added: a site its shape asks that was not asked,
     * a count the case states that no comparison held, and a text refused for a length that was neither written again
     * nor refused when read again.
     */
    static List<String> judged(Case c, Supplier<List<String>> judge) {
        Tally.judged++;
        int counts = Tally.counts;
        int again = Tally.again + Tally.unread;
        int written = Tally.again;
        Set<String> asked = Entries.begin(new TreeSet<>());
        List<String> differences;
        try {
            differences = new ArrayList<>(judge.get());
        } finally {
            Entries.end();
        }
        for (String name : required(c, Tally.again > written)) {
            if (!asked.contains(name)) {
                differences.add("fault of the reader: it asked no " + name);
            }
        }
        Refusal refused = c.refused();
        if (refused != null && refused.count() != null && Tally.counts == counts) {
            differences.add("fault of the reader: it compared no count, and the case states " + refused.count());
        }
        if (c.value() == null && refused != null && refused.constraint() != null
                && Tally.again + Tally.unread == again) {
            differences.add("fault of the reader: it read nothing again of a text refused for " + refused.constraint());
        }
        return differences;
    }
}
