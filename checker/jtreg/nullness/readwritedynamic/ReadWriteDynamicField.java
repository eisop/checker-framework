/*
 * @test
 *
 * @summary A field of a class that is not annotated for the Nullness Checker is read-write
 * sensitive under conservative defaults: Nullable where it is read, NonNull where it is written.
 * See https://github.com/eisop/checker-framework/issues/1358 .
 *
 * @compile/fail/ref=ReadWriteDynamicField.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AuseConservativeDefaultsForUncheckedCode=source ReadWriteDynamicField.java
 */
import org.checkerframework.checker.initialization.qual.UnknownInitialization;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyNull;
import org.checkerframework.framework.qual.AnnotatedFor;

public class ReadWriteDynamicField {
    class Unannotated {
        Object f;

        Object g;

        String s;

        Integer i;

        Unannotated next;
    }

    @AnnotatedFor("nullness")
    class Use {
        void read(Unannotated u) {
            // The field is read, so it is @Nullable.
            @NonNull Object o = u.f;
        }

        void writeNull(Unannotated u) {
            // The field is written, so it requires @NonNull.
            u.f = null;
        }

        void writeNullable(Unannotated u, @Nullable Object v) {
            u.f = v;
        }

        void writeNonNull(Unannotated u, @NonNull Object v) {
            // OK: the field is written, and a @NonNull value satisfies that.
            u.f = v;
        }

        void fieldToField(Unannotated a, Unannotated b) {
            // Both sides are dynamic, and are resolved independently: the left-hand side is
            // written so it requires @NonNull, and the right-hand side is read so it is @Nullable.
            a.f = b.g;
        }

        void readInitialization(Unannotated u) {
            // The initialization hierarchy has no read-write dynamic qualifier, so the field keeps
            // the conservative top default there: @UnknownInitialization.
            u.f.toString();
        }

        // A read is @Nullable wherever its value is used, not only on an assignment's right-hand
        // side; it must not be treated as a write because it reaches the left of a check.

        @UnknownInitialization @PolyNull Object id(@UnknownInitialization @PolyNull Object x) {
            return x;
        }

        void readIntoPoly(Unannotated u) {
            // OK: the argument is @Nullable, so the result is @Nullable.
            @Nullable Object o = id(u.f);
        }

        void readIntoConditional(Unannotated u, boolean b) {
            // OK: the conditional expression is @Nullable.
            @Nullable Object o = b ? u.f : "x";
        }

        <T extends @Nullable Object> T make() {
            throw new RuntimeException();
        }

        <T extends @Nullable Object> T genericId(T x) {
            return x;
        }

        void writeInferred(Unannotated u) {
            // OK: the LHS target type for type argument inference is @NonNull, not dynamic.
            u.f = make();
            // Error: inferred against @NonNull, never leaking @ReadWriteDynamicNull.
            u.f = genericId(null);
        }

        void chainedAssignment(Unannotated u) {
            // OK: both writes receive a @NonNull value.
            u.f = u.g = "x";
            // Errors on both assignments, reporting @Nullable rather than @ReadWriteDynamicNull.
            u.f = u.g = null;
        }

        void flowAndLambda(Unannotated u) {
            u.f = "x";
            // OK: flow-refined after write.
            @NonNull Object o = u.f;
            Runnable r =
                    () -> {
                        // Error: refinement is cleared inside the lambda, yielding @Nullable.
                        @NonNull Object captured = u.f;
                    };
        }

        void nestedAndCompound(Unannotated u) {
            // Dereference of u.next is a read (@Nullable), while writing .f requires @NonNull.
            u.next.f = null;
            // OK: String concatenation allows null on read and produces @NonNull on write.
            u.s += "x";
            // Error: unboxing u.i reads it as @Nullable.
            u.i += 1;
        }
    }

    @AnnotatedFor("nullness")
    class Sub extends Unannotated {
        void inherited() {
            // Read via unqualified identifier yields @Nullable.
            @NonNull Object o = f;
            // Writes via unqualified, parenthesized, this, and super forms require @NonNull.
            f = null;
            (f) = null;
            this.f = null;
            super.f = null;
        }
    }
}
