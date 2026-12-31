// Test case for https://github.com/eisop/checker-framework/issues/3264 :
// a dependent type or a precondition that mentions an argument is about the value that is passed.
// If another argument changes the value of the expression, it is not about the expression.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.HashMap;
import java.util.Map;

public class EisopIssue3264 {
    Map<String, String> map = new HashMap<>();
    @Nullable Object field;

    // Return types.

    static @KeyFor("#1") String anyKey(Map<String, String> m, @Nullable Object other) {
        return m.keySet().iterator().next();
    }

    static void returnType(Map<String, String> m, Map<String, String> n) {
        String k = anyKey(m, m = n);
        // :: error: (dereference.of.nullable)
        m.get(k).toString();
        String k2 = anyKey(m, n = m);
        m.get(k2).toString();
    }

    // Parameter types.  The type of an argument is about the time at which it is evaluated.

    static void use(Map<String, String> m, @KeyFor("#1") String k, @Nullable Object other) {}

    static void useReversed(@KeyFor("#3") String k, Object other, Map<String, String> m) {}

    static void parameterType(
            Map<String, String> m, Map<String, String> n, @KeyFor("#1") String keyOfM) {
        // :: error: (expression.unparsable.type.invalid) :: error: (argument.type.incompatible)
        use(m, anyKey(m = n, null), null);
    }

    static void changedAfterBoth(
            Map<String, String> m, Map<String, String> n, @KeyFor("#1") String keyOfM) {
        use(m, keyOfM, m = n);
    }

    static void changedInBetween(
            Map<String, String> m, Map<String, String> n, @KeyFor("#1") String keyOfM) {
        // :: error: (expression.unparsable.type.invalid) :: error: (argument.type.incompatible)
        useReversed(keyOfM, m = n, m);
    }

    // The method might assign the field `map`.
    @KeyFor("this.map") String key() {
        map = new HashMap<>();
        String k = "k";
        map.put(k, "");
        return k;
    }

    @SuppressWarnings("purity.not.sideeffectfree.call") // `next` on a new iterator
    @SideEffectFree
    @KeyFor("this.map") String keyWithoutSideEffects() {
        return map.keySet().iterator().next();
    }

    void methodCall() {
        // :: error: (dereference.of.nullable)
        map.get(key()).toString();
        String k = key();
        map.get(k).toString();
        map.get(keyWithoutSideEffects()).toString();
    }

    // Preconditions.

    @RequiresNonNull("#1.field")
    static void requires(EisopIssue3264 o, @Nullable Object other) {
        o.field.toString();
    }

    static void precondition(EisopIssue3264 o, EisopIssue3264 p) {
        if (o.field != null && p.field != null) {
            requires(o, p);
            // :: error: (contracts.precondition.not.satisfied)
            requires(o, o = p);
        }
    }

    // Constructors.

    EisopIssue3264() {}

    EisopIssue3264(Map<String, String> m, @KeyFor("#1") String k, @Nullable Object other) {}

    static void constructor(
            Map<String, String> m, Map<String, String> n, @KeyFor("#1") String keyOfM) {
        new EisopIssue3264(m, keyOfM, m = n);
        // :: error: (argument.type.incompatible)
        new EisopIssue3264(n, anyKey(n = new HashMap<>(), null), null);
    }
}
