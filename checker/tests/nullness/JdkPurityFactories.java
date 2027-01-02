// @below-java11-jdk-skip-test
// Tests purity annotations of static factory methods in the annotated JDK. A method that only
// stores its arguments, or that creates an object from immutable values, is side-effect-free. A
// method that calls a method of an argument, or code that a provider supplies, is not.

import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.Period;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Locale;
import java.util.Spliterators;
import java.util.concurrent.TimeUnit;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Predicate;

public class JdkPurityFactories {
    @SideEffectFree
    void sideEffectFree(
            Comparator<String> comparator,
            Object o,
            int[] a,
            long[] words,
            Clock clock,
            Duration duration,
            LocalDate date) {
        Function.identity();
        BinaryOperator.minBy(comparator);
        Predicate.isEqual(o);
        Spliterators.spliterator(a, 0);
        BitSet.valueOf(words);
        Character.valueOf('a');
        Period.ofDays(1);
        Instant.ofEpochMilli(1);
        Instant.now();
        LocalDateTime.of(LocalDate.of(2026, 1, 1), LocalTime.of(1, 1));
        ZoneOffset.ofHours(1);
        Period.between(date, date);
        Clock.systemUTC();
        Clock.tick(clock, duration);
        Clock.offset(clock, duration);
    }

    @Pure
    boolean pure(float f, int i, ChronoUnit unit) {
        return Float.isFinite(f)
                && Year.isLeap(i)
                && Month.of(i) == Month.MAY
                && TimeUnit.of(unit) == TimeUnit.DAYS
                && Locale.getDefault() == Locale.ROOT
                && Runtime.getRuntime() == Runtime.getRuntime();
    }

    // These methods are side-effect-free, but can return another object for each call.

    @Pure
    Instant now() {
        // :: error: (purity.not.deterministic.call)
        return Instant.now();
    }

    @Pure
    Clock systemUTC() {
        // :: error: (purity.not.deterministic.call)
        return Clock.systemUTC();
    }

    @SideEffectFree
    void notSideEffectFree(Predicate<String> predicate, Instant instant, ZoneId zone) {
        // :: error: (purity.not.sideeffectfree.call)
        Predicate.not(predicate);
        // :: error: (purity.not.sideeffectfree.call)
        LocalDateTime.ofInstant(instant, zone);
        // The first call reads the system properties, which can call a security manager.
        // :: error: (purity.not.sideeffectfree.call)
        Locale.getDefault(Locale.Category.DISPLAY);
    }
}
