// @below-java11-jdk-skip-test
// Tests purity annotations of static factory methods in the annotated JDK. A method that only
// stores its arguments, or that creates an object from immutable values, is side-effect-free. A
// method that calls a method of an argument, or code that a provider supplies, is not.

import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.Period;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.BitSet;
import java.util.Comparator;
import java.util.Spliterators;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Predicate;

public class JdkPurityFactories {
    @SideEffectFree
    void sideEffectFree(Comparator<String> comparator, Object o, int[] a, long[] words) {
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
    }

    @Pure
    boolean pure(float f, int i) {
        return Float.isFinite(f) && Year.isLeap(i) && Month.of(i) == Month.MAY;
    }

    @SideEffectFree
    void notSideEffectFree(Predicate<String> predicate, Instant instant, ZoneId zone) {
        // :: error: (purity.not.sideeffectfree.call)
        Predicate.not(predicate);
        // :: error: (purity.not.sideeffectfree.call)
        LocalDateTime.ofInstant(instant, zone);
    }
}
