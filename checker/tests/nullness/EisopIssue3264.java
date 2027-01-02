// Test case for https://github.com/eisop/checker-framework/issues/3264 :
// a dependent type or a precondition that mentions an argument is about the value that is passed.
// If another argument changes the value of the expression, it is not about the expression.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.PolyKeyFor;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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

    // The invoked method can change the value of a method call in an argument.

    @Pure
    Map<String, String> getMap() {
        return map;
    }

    @KeyFor("#1") String replaceMap(Map<String, String> m) {
        map = new HashMap<>();
        return m.keySet().iterator().next();
    }

    void invokedMethod() {
        String k = replaceMap(getMap());
        // :: error: (dereference.of.nullable)
        getMap().get(k).toString();
        Map<String, String> saved = getMap();
        String k2 = replaceMap(saved);
        saved.get(k2).toString();
    }

    // The same for a method call in the receiver.

    static EisopIssue3264 current = new EisopIssue3264();

    @Pure
    static EisopIssue3264 getCurrent() {
        return current;
    }

    void invokedMethodOnCall() {
        String k = getCurrent().key();
        // :: error: (dereference.of.nullable)
        getCurrent().map.get(k).toString();
        String k2 = getCurrent().keyWithoutSideEffects();
        getCurrent().map.get(k2).toString();
    }

    // The type mentions another argument, which contains no method call.

    static @KeyFor("#2") String keyOfSecond(Object o, Map<String, String> m) {
        return m.keySet().iterator().next();
    }

    void otherArgument(Map<String, String> m) {
        String k = keyOfSecond(getMap(), m);
        m.get(k).toString();
    }

    // Parameter types.  The type of an argument is about the time at which it is evaluated.

    static void use(Map<String, String> m, @KeyFor("#1") String k, @Nullable Object other) {}

    static void useReversed(@KeyFor("#3") String k, Object other, Map<String, String> m) {}

    static void parameterType(Map<String, String> m, Map<String, String> n) {
        // :: error: (argument.type.incompatible)
        use(m, anyKey(m = n, null), null);
    }

    static void changedAfterBoth(
            Map<String, String> m, Map<String, String> n, @KeyFor("#1") String keyOfM) {
        use(m, keyOfM, m = n);
    }

    static void changedInBetween(
            Map<String, String> m, Map<String, String> n, @KeyFor("#1") String keyOfM) {
        // :: error: (argument.type.incompatible)
        useReversed(keyOfM, m = n, m);
    }

    // An expression that contains the changed value.

    static void useField(EisopIssue3264 o, @Nullable Object other, @KeyFor("#1.map") String k) {}

    void useOwnField(@Nullable Object other, @KeyFor("this.map") String k) {}

    static void field(EisopIssue3264 o, EisopIssue3264 p, @KeyFor("#1.map") String k) {
        useField(o, p = o, k);
        // :: error: (argument.type.incompatible)
        useField(o, o = p, k);
    }

    static void receiver(EisopIssue3264 o, EisopIssue3264 p, @KeyFor("#1.map") String k) {
        o.useOwnField(p = o, k);
        // :: error: (argument.type.incompatible)
        o.useOwnField(o = p, k);
    }

    // Each variable-arity argument is checked for the time at which it is evaluated.

    static void useAll(Map<String, String> m, @KeyFor("#1") String... keys) {}

    @SideEffectFree
    static @PolyKeyFor String first(@PolyKeyFor String key, Map<String, String> ignored) {
        return key;
    }

    static void varargs(Map<String, String> m, Map<String, String> n, @KeyFor("#1") String keyOfM) {
        useAll(m, keyOfM, first(keyOfM, n = m));
        // :: error: (argument.type.incompatible)
        useAll(m, keyOfM, first(keyOfM, m = n));
    }

    // An argument without a side effect is checked like the argument before it.
    static void consecutiveVarargs(
            Map<String, String> m, Map<String, String> n, @KeyFor("#1") String keyOfM) {
        useAll(m, keyOfM, keyOfM, first(keyOfM, n = m), keyOfM);
        useAll(
                m,
                keyOfM,
                keyOfM,
                // :: error: (argument.type.incompatible)
                first(keyOfM, m = n),
                // :: error: (argument.type.incompatible)
                keyOfM);
    }

    static void existingArray(
            Map<String, String> m, Map<String, String> n, @KeyFor("#1") String[] keysOfM) {
        useAll(m, keysOfM);
        // :: error: (argument.type.incompatible)
        useAll(m, m == (m = n) ? keysOfM : keysOfM);
    }

    static void noVariableArguments(Map<String, String> m, Map<String, String> n) {
        useAll(m = n);
    }

    // The annotation is on a type argument.

    static List<@KeyFor("#1") String> keys(Map<String, String> m, @Nullable Object other) {
        return new ArrayList<>(m.keySet());
    }

    static void typeArgument(Map<String, String> m, Map<String, String> n) {
        for (String k : keys(m, n = m)) {
            m.get(k).toString();
        }
        for (String k : keys(m, m = n)) {
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    // The type of a lambda parameter comes from a result whose annotation mentions a changed value.
    void lambdaParameter(Map<String, String> m, Map<String, String> n) {
        keys(m, m = n).forEach(k -> k.toString());
        keys(unannotated(), null).forEach(k -> k.toString());
        // :: error: (dereference.of.nullable)
        keys(getMap(), null).forEach(k -> getMap().get(k).toString());
    }

    Map<String, String> unannotated() {
        return map;
    }

    // The changed arguments of two calls are different values.

    static void useList(
            Map<String, String> m, @Nullable Object other, List<@KeyFor("#1") String> l) {}

    static void useLast(Map<String, String> m, @Nullable Object other, @KeyFor("#1") String k) {}

    static void twoCalls(
            Map<String, String> m,
            Map<String, String> n,
            Map<String, String> p,
            Map<String, String> q) {
        // :: error: (argument.type.incompatible)
        useList(m, m = n, keys(p, p = q));
        for (String k : keys(p, p = q)) {
            // :: error: (argument.type.incompatible)
            useLast(m, m = n, k);
        }
    }

    // The expression mentions two parameters.

    @Pure
    static Map<String, String> select(Map<String, String> m, int i) {
        return m;
    }

    static void useSelected(
            Map<String, String> m,
            int i,
            @KeyFor("EisopIssue3264.select(#1, #2)") String k,
            @Nullable Object other) {}

    static void twoParameters(
            Map<String, String> m,
            int i,
            @KeyFor("EisopIssue3264.select(#1, #2)") String k,
            Map<String, String> n) {
        useSelected(m, i, k, i = 3);
        // :: error: (argument.type.incompatible)
        useSelected(n, i, first(k, n = m), null);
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

    // The enclosing instance of an inner class.

    class Inner {
        Inner(@KeyFor("map") String k, @Nullable Object other) {}
    }

    static void enclosingInstance(EisopIssue3264 o, EisopIssue3264 p, @KeyFor("#1.map") String k) {
        o.new Inner(k, o = p);
    }

    static void changedEnclosingInstance(
            EisopIssue3264 o, EisopIssue3264 p, @KeyFor("#1.map") String k) {
        // :: error: (argument.type.incompatible)
        o.new Inner((o = p) == p ? k : k, null);
    }
}
