// Test case for https://github.com/eisop/checker-framework/issues/3270 :
// a method that is not deterministic can return another value each time, so a dependent type must
// not mention a call of the method.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public abstract class EisopIssue3270 {
    @SideEffectFree
    abstract Map<String, String> sideEffectFree();

    abstract Map<String, String> unannotated();

    @Pure
    abstract Map<String, String> pure();

    @SideEffectFree
    static @KeyFor("#1") String key(Map<String, String> m) {
        for (String k : m.keySet()) {
            return k;
        }
        throw new IllegalArgumentException();
    }

    static void use(Map<String, String> m, @KeyFor("#1") String k) {}

    void result() {
        String k1 = key(sideEffectFree());
        // :: error: (dereference.of.nullable)
        sideEffectFree().get(k1).toString();
        String k2 = key(unannotated());
        // :: error: (dereference.of.nullable)
        unannotated().get(k2).toString();
        String k3 = key(pure());
        pure().get(k3).toString();
    }

    void localVariable() {
        Map<String, String> saved = sideEffectFree();
        String k = key(saved);
        saved.get(k).toString();
    }

    void receiver() {
        for (String k : unannotated().keySet()) {
            // :: error: (dereference.of.nullable)
            unannotated().get(k).toString();
        }
        for (String k : pure().keySet()) {
            pure().get(k).toString();
        }
    }

    void parameter() {
        // :: error: (argument.type.incompatible)
        use(sideEffectFree(), key(sideEffectFree()));
        use(pure(), key(pure()));
    }

    // The type of the result itself is not an error.
    void lambdaParameter() {
        unannotated().keySet().forEach(k -> k.toString());
        unannotated().keySet().stream().map(k -> k).toArray();
        List<String> l = new ArrayList<>(unannotated().keySet());
    }
}
