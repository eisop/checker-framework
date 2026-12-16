import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

// The capture of a wildcard keeps the annotation on a use of a type variable in the bound of the
// type parameter, as @Nullable T in U extends Pair<T, @Nullable T>, and that annotation does not
// apply to the other uses of the type variable in that bound.
class EisopIssue2911 {
    static class Pair<A extends @Nullable Object, B extends @Nullable Object> {
        A first;
        B second;

        Pair(A a, B b) {
            first = a;
            second = b;
        }
    }

    abstract static class Second<T extends Object, U extends Pair<T, @Nullable T>> {
        abstract U get();
    }

    abstract static class First<T extends Object, U extends Pair<@Nullable T, T>> {
        abstract U get();
    }

    // The type parameter that the bound refers to is declared later.
    abstract static class Later<U extends Pair<T, @Nullable T>, T extends Object> {
        abstract U get();
    }

    abstract static class NonNullUse<T extends @Nullable Object, U extends Pair<T, @NonNull T>> {
        abstract U get();
    }

    abstract static class Nested<T extends Object, U extends List<Pair<T, @Nullable T>>> {
        abstract U get();
    }

    abstract static class InWildcard<T extends Object, U extends List<? extends @Nullable T>> {
        abstract U get();
    }

    abstract static class Direct<T extends Object, U extends @Nullable T> {
        abstract U get();
    }

    void second(Second<?, ?> c) {
        c.get().first.hashCode();
        // :: error: (dereference.of.nullable)
        c.get().second.hashCode();
    }

    void secondExtends(Second<? extends Object, ?> c, Second<? extends String, ?> d) {
        c.get().first.hashCode();
        // :: error: (dereference.of.nullable)
        c.get().second.hashCode();
        d.get().first.hashCode();
        // :: error: (dereference.of.nullable)
        d.get().second.hashCode();
    }

    void secondSuper(Second<? super String, ?> c) {
        c.get().first.hashCode();
        // :: error: (dereference.of.nullable)
        c.get().second.hashCode();
    }

    void secondBoth(
            Second<?, ? extends Pair<?, ?>> c, Second<String, ?> d, Second<?, ? extends Object> e) {
        c.get().first.hashCode();
        // :: error: (dereference.of.nullable)
        c.get().second.hashCode();
        d.get().first.hashCode();
        // :: error: (dereference.of.nullable)
        d.get().second.hashCode();
        e.get().first.hashCode();
        // :: error: (dereference.of.nullable)
        e.get().second.hashCode();
    }

    void first(First<?, ?> c) {
        // :: error: (dereference.of.nullable)
        c.get().first.hashCode();
        c.get().second.hashCode();
    }

    void later(Later<?, ?> c) {
        c.get().first.hashCode();
        // :: error: (dereference.of.nullable)
        c.get().second.hashCode();
    }

    void nonNullUse(NonNullUse<?, ?> c, NonNullUse<? extends @Nullable Object, ?> d) {
        // :: error: (dereference.of.nullable)
        c.get().first.hashCode();
        c.get().second.hashCode();
        // :: error: (dereference.of.nullable)
        d.get().first.hashCode();
        d.get().second.hashCode();
    }

    void nested(Nested<?, ?> c) {
        c.get().get(0).first.hashCode();
        // :: error: (dereference.of.nullable)
        c.get().get(0).second.hashCode();
    }

    void inWildcard(InWildcard<?, ?> c) {
        // :: error: (dereference.of.nullable)
        c.get().get(0).hashCode();
    }

    void direct(Direct<?, ?> c) {
        // :: error: (dereference.of.nullable)
        c.get().hashCode();
    }

    // Without wildcards: the two uses of T in the bound of U are distinct.
    void noWildcard(
            Second<String, Pair<String, @Nullable String>> c,
            // :: error: (type.argument.type.incompatible)
            Second<String, Pair<String, String>> d,
            // :: error: (type.argument.type.incompatible)
            Second<String, Pair<@Nullable String, @Nullable String>> e) {
        c.get().first.hashCode();
        // :: error: (dereference.of.nullable)
        c.get().second.hashCode();
    }

    abstract static class Box<A extends @Nullable Object> {
        abstract A val();
    }

    // An annotated use of an F-bounded type parameter: the annotation applies to that use only,
    // not to the reference to T in its own bound.
    abstract static class FBounded<T extends Box<T>, U extends List<@Nullable T>> {
        abstract U get();
    }

    abstract static class MyBox extends Box<MyBox> {}

    void fBounded(FBounded<?, ?> c) {
        // :: error: (dereference.of.nullable)
        c.get().get(0).val().hashCode();
    }

    void fBoundedControl(FBounded<MyBox, ?> c) {
        // :: error: (dereference.of.nullable)
        c.get().get(0).val().hashCode();
    }

    // An annotated direct bound of a type parameter whose bound is F-bounded: the annotation
    // applies to that use of T only, not to the reference to T in its own bound.
    abstract static class DirectFBounded<T extends @Nullable Box<T>, U extends @NonNull T> {
        abstract U get();
    }

    abstract static class DirectFBoundedNullable<T extends Box<T>, U extends @Nullable T> {
        abstract U get();
    }

    abstract static class DeepFBounded<T extends @Nullable Box<List<T>>, U extends @NonNull T> {
        abstract U get();
    }

    abstract static class DirectAndNested<
            T extends @Nullable Box<T>, U extends @NonNull T, W extends List<@NonNull T>> {
        abstract U get();

        abstract W list();
    }

    abstract static class ChainedFBounded<
            T extends @Nullable Box<T>, V extends T, U extends @NonNull V> {
        abstract U get();
    }

    static class Rec extends Box<@Nullable Rec> {
        @Override
        @Nullable Rec val() {
            return null;
        }
    }

    // An instantiation for which val() returns null.
    static class RecDirect extends DirectFBounded<@Nullable Rec, Rec> {
        @Override
        Rec get() {
            return new Rec();
        }
    }

    void directFBounded(DirectFBounded<?, ?> c) {
        c.get().hashCode();
        // :: error: (dereference.of.nullable)
        c.get().val().hashCode();
    }

    void directFBoundedWitness() {
        directFBounded(new RecDirect());
    }

    void directFBoundedNullable(DirectFBoundedNullable<?, ?> c) {
        // c.get() may be null, but val() returns the original T, which is non-null.
        // :: error: (dereference.of.nullable)
        Object v = c.get().val();
        v.hashCode();
    }

    void deepFBounded(DeepFBounded<?, ?> c) {
        c.get().hashCode();
        // :: error: (dereference.of.nullable)
        c.get().val().get(0).hashCode();
    }

    void directAndNested(DirectAndNested<?, ?, ?> c) {
        c.get().hashCode();
        // :: error: (dereference.of.nullable)
        c.get().val().hashCode();
        c.list().get(0).hashCode();
        // :: error: (dereference.of.nullable)
        c.list().get(0).val().hashCode();
    }

    void chainedFBounded(ChainedFBounded<?, ?, ?> c) {
        c.get().hashCode();
        // :: error: (dereference.of.nullable)
        c.get().val().hashCode();
    }
}
