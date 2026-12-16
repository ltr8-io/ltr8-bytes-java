package io.ltr8.bytes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;

/**
 * The bytes a call allocates on the calling thread, from HotSpot's per-thread counter, which counts every byte the
 * thread's allocator hands out whether or not it outlives the call. The technique of the allocation harness this
 * library was built beside, copied rather than depended on, so that the library's claims travel with it.
 *
 * <p><b>Run in the interpreter</b> ({@code -Xint}, the build's {@code parseAllocation} task), which allocates
 * exactly what the bytecode does, the same on every run. Compiled code only allocates less: C2 removes an object it
 * proves unneeded, at one call site and not another, so a compiled figure moves with what was inlined. Every
 * assertion here therefore holds under the JIT too, against smaller figures. The first calls are not counted: they
 * link the call sites and initialise the classes, once per JVM.
 *
 * <p><b>Beyond the value</b> is a difference: the bytes of the call less the bytes of building the same value
 * directly, as the call builds it, measured the same way. What is left is what the call allocates and drops, and what
 * the JDK spends on the value, which differs from one JDK to the next, cancels.
 *
 * <p>Each figure is a ceiling, and a call fails only by allocating more: a figure guards against a regression, and a
 * JDK that allocates less has made none. A call held to allocate nothing is held to zero. The figures are of one
 * object layout, which the build's {@code parseAllocation} task sets.
 */
final class AllocationProbe {

    /** Keeps each call's result reachable to the end of the loop, so nothing measured is optimised away. */
    static volatile Object sink;

    private static final int WARM_UP = 200;
    private static final int ITERATIONS = 1_000;

    private AllocationProbe() {
    }

    static boolean supported() {
        return ManagementFactory.getThreadMXBean() instanceof ThreadMXBean bean && bean.isThreadAllocatedMemoryEnabled();
    }

    /** Bytes per call of {@code work}, net of the loop's own: an empty run of the same shape is subtracted. */
    static long bytesPerCall(Runnable work) {
        Runnable empty = () -> sink = null;
        for (int i = 0; i < WARM_UP; i++) {
            work.run();
            empty.run();
        }
        long overhead = allocatedBy(empty);
        long measured = allocatedBy(work);
        sink = null;
        return Math.round(Math.max(0, measured - overhead) / (double) ITERATIONS);
    }

    private static long allocatedBy(Runnable work) {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = bean.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < ITERATIONS; i++) {
            work.run();
        }
        return bean.getCurrentThreadAllocatedBytes() - before;
    }

    /** The frames on the calling thread's stack: a thrown refusal's stack trace grows with it. */
    static int stackDepth() {
        return StackWalker.getInstance().walk(frames -> (int) frames.count());
    }

    /**
     * The frames below each measured call: the test runner's own stack is under them, and differs with its version,
     * so the frames are made up to this many and a stack trace is the same size on every runner. A parameterized
     * test's runner is some 145 frames deep. Every call is measured from here, not a thrown refusal alone, since a
     * {@code tryParse} of base64 builds the JDK decoder's exception and drops it.
     */
    static final int CALLER_DEPTH = 200;

    private static long measured(Runnable work) {
        return fromDepth(CALLER_DEPTH, () -> bytesPerCall(work));
    }

    private static long fromDepth(int depth, java.util.function.LongSupplier measure) {
        int below = stackDepth();
        assertTrue(below < depth, "the runner's stack is " + below + " frames deep, past " + depth);
        return below + 1 == depth ? measure.getAsLong() : fromDepth(depth, measure);
    }

    /** The claims of one test, each measured, printed and asserted as it is made. */
    static final class Ledger {

        /** Prints the heading the rows that follow are read under. */
        Ledger(String title) {
            System.out.printf("%s (JDK %s, %s, %s)%n%-72s %6s %6s %6s%n", title, Runtime.version(),
                    System.getProperty("java.vm.name"), System.getProperty("java.vm.info"), "entry point and input",
                    "total", "value", "beyond");
        }

        /** A successful call that allocates its value and nothing else. */
        void noneBeyond(String entry, Runnable call, Runnable value) {
            long beyond = beyond(entry, call, value);
            assertEquals(0, beyond, entry + " allocated " + beyond + " bytes beyond its value");
        }

        /** A successful call that allocates its value and at most {@code ceiling} bytes besides. */
        void beyondAtMost(String entry, Runnable call, Runnable value, long ceiling) {
            assertAtMost(ceiling, beyond(entry, call, value), entry + ": bytes beyond its value");
        }

        /** A call that returns no value, or refuses without throwing, and allocates nothing. */
        void none(String entry, Runnable call) {
            long total = total(entry, call);
            assertEquals(0, total, entry + " allocated " + total + " bytes");
        }

        /** A call that returns no value, or refuses without throwing, and allocates at most {@code ceiling} bytes. */
        void atMost(String entry, Runnable call, long ceiling) {
            assertAtMost(ceiling, total(entry, call), entry + ": bytes");
        }

        /**
         * A throwing form's refusal, at most {@code ceiling} bytes: the exception, its message and its stack trace,
         * the last growing with the caller's stack, which is {@link AllocationProbe#CALLER_DEPTH} frames deep.
         */
        void throwsAtMost(String entry, Class<? extends RuntimeException> refusal, Runnable call, long ceiling) {
            assertAtMost(ceiling, thrown(entry, refusal, call), entry + ": bytes");
        }

        /**
         * A throwing form's refusal that builds a value before it refuses, as a decode builds the JDK's text, and
         * allocates at most {@code ceiling} bytes besides.
         */
        void throwsBeyondAtMost(String entry, Class<? extends RuntimeException> refusal, Runnable call, Runnable value,
                long ceiling) {
            long total = thrown(entry, refusal, call);
            long own = measured(value);
            System.out.printf("%-72s %6d %6d %6d%n", "  beyond the value it builds first", total, own, total - own);
            assertAtMost(ceiling, total - own, entry + ": bytes beyond the value it builds first");
        }

        /** The row reports the depth of the frame that calls the entry point, taken on the first call. */
        private long thrown(String entry, Class<? extends RuntimeException> refusal, Runnable call) {
            assertThrows(refusal, call::run, entry);
            int[] callerDepth = new int[1];
            Runnable caught = () -> {
                if (callerDepth[0] == 0) {
                    callerDepth[0] = stackDepth() + 1;
                }
                try {
                    call.run();
                } catch (RuntimeException e) {
                    sink = e;
                }
            };
            long total = measured(caught);
            System.out.printf("%-72s %6d %6s %6d%n", entry + " [caller " + callerDepth[0] + " frames deep]", total,
                    "-", total);
            return total;
        }

        private long beyond(String entry, Runnable call, Runnable value) {
            long total = measured(call);
            long own = measured(value);
            System.out.printf("%-72s %6d %6d %6d%n", entry, total, own, total - own);
            return total - own;
        }

        private long total(String entry, Runnable call) {
            long total = measured(call);
            System.out.printf("%-72s %6d %6s %6d%n", entry, total, "-", total);
            return total;
        }

        private static void assertAtMost(long ceiling, long measured, String what) {
            assertTrue(measured <= ceiling, what + ": " + measured + ", more than " + ceiling);
        }
    }
}
