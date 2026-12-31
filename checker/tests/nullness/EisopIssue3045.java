// The string of a dependent type annotation gives a method only by its name. At a call, the types
// of the receiver and the arguments can differ from those in the declaration, so that the string
// selects another overload. Then the annotation cannot be expressed there. Each expected
// `dereference.of.nullable` is a NullPointerException at run time.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.Collections;
import java.util.Map;

// The key methods call `next` on a new iterator, which is not a visible side effect.
@SuppressWarnings("purity.not.sideeffectfree.call")
class EisopIssue3045Base {
    private final Map<String, String> good = Collections.singletonMap("key", "value");

    @Pure
    final Map<String, String> map(Object o) {
        return good;
    }

    // No subclass declares another method with this name.
    @Pure
    final Map<String, String> unambiguous(Object o) {
        return good;
    }

    @Pure
    Map<String, String> overridden(Object o) {
        return good;
    }

    // Overloads that are not applicable to a call with one argument.
    @Pure
    Map<String, String> otherArity(Object o) {
        return good;
    }

    @Pure
    private Map<String, String> privateMap(Object o) {
        return good;
    }

    @SideEffectFree
    @KeyFor("map(\"x\")")
    String key() {
        return map("x").keySet().iterator().next();
    }

    @SideEffectFree
    @KeyFor("map(#1)") String keyFor(Object o) {
        return map(o).keySet().iterator().next();
    }

    @SideEffectFree
    @KeyFor("overridden(\"x\")")
    String overriddenKey() {
        return overridden("x").keySet().iterator().next();
    }

    @SideEffectFree
    @KeyFor("otherArity(\"x\")")
    String otherArityKey() {
        return otherArity("x").keySet().iterator().next();
    }

    void use(@KeyFor("map(\"x\")") String k) {
        map("x").get(k).toString();
    }

    void usePrivate(@KeyFor("privateMap(\"x\")") String k) {
        privateMap("x").get(k).toString();
    }
}

// The key methods call `next` on a new iterator, which is not a visible side effect.
@SuppressWarnings("purity.not.sideeffectfree.call")
public class EisopIssue3045 extends EisopIssue3045Base {
    private final Map<String, String> bad = Collections.emptyMap();

    @Pure
    Map<String, String> map(String s) {
        return bad;
    }

    @Pure
    @Override
    Map<String, String> overridden(Object o) {
        return super.overridden(o);
    }

    @Pure
    Map<String, String> otherArity(Object o, Object p) {
        return bad;
    }

    // This does not override the private method of the superclass.
    @Pure
    Map<String, String> privateMap(Object o) {
        return bad;
    }

    @SideEffectFree
    @KeyFor("super.map(\"x\")")
    String superKey() {
        return super.map("x").keySet().iterator().next();
    }

    @SideEffectFree
    @KeyFor("super.unambiguous(\"x\")")
    String unambiguousKey() {
        return super.unambiguous("x").keySet().iterator().next();
    }

    void useSuper(@KeyFor("super.map(\"x\")") String k) {
        super.map("x").get(k).toString();
    }

    void superOnOther(EisopIssue3045 other) {
        // :: error: (dereference.of.nullable)
        other.map("x").get(other.superKey()).toString();
        other.unambiguous("x").get(other.unambiguousKey()).toString();
    }

    void superOnThis() {
        super.map("x").get(superKey()).toString();
        // :: error: (dereference.of.nullable)
        this.map("x").get(superKey()).toString();
    }

    void inheritedOnThis() {
        // :: error: (dereference.of.nullable)
        map("x").get(key()).toString();
    }

    void superParameter(EisopIssue3045 other, String k) {
        if (other.map("x").containsKey(k)) {
            // :: error: (expression.unparsable.type.invalid) :: error: (argument.type.incompatible)
            other.useSuper(k);
            // :: error: (expression.unparsable.type.invalid) :: error: (argument.type.incompatible)
            other.use(k);
        }
        if (super.map("x").containsKey(k)) {
            useSuper(k);
        }
    }

    void privateMethod(EisopIssue3045 other, String k) {
        if (other.privateMap("x").containsKey(k)) {
            // :: error: (expression.unparsable.type.invalid) :: error: (argument.type.incompatible)
            other.usePrivate(k);
        }
    }

    // The type of the argument selects the overload.
    void adaptedParameter(EisopIssue3045 other, String s, Object o) {
        // :: error: (dereference.of.nullable)
        other.map(s).get(other.keyFor(s)).toString();
        other.map(o).get(other.keyFor(o)).toString();
    }

    void sameMethod(EisopIssue3045 other) {
        other.overridden("x").get(other.overriddenKey()).toString();
        other.otherArity("x").get(other.otherArityKey()).toString();
    }
}

// This class inherits the overload.
class EisopIssue3045Sub extends EisopIssue3045 {
    void intermediate(EisopIssue3045Sub other) {
        // :: error: (dereference.of.nullable)
        other.map("x").get(other.key()).toString();
        // :: error: (dereference.of.nullable)
        other.map("x").get(super.superKey()).toString();
        other.unambiguous("x").get(other.unambiguousKey()).toString();
    }
}

// The overload is declared in the same class, and is selected for the type of the argument.
// The key methods call `next` on a new iterator, which is not a visible side effect.
@SuppressWarnings("purity.not.sideeffectfree.call")
class EisopIssue3045SameClass {
    private final Map<String, String> good = Collections.singletonMap("key", "value");
    private final Map<String, String> bad = Collections.emptyMap();

    @Pure
    Map<String, String> map(Object o) {
        return good;
    }

    @Pure
    Map<String, String> map(String s) {
        return bad;
    }

    @SideEffectFree
    @KeyFor("map(#1)") String keyFor(Object o) {
        return map(o).keySet().iterator().next();
    }

    void argument(String s, Object o) {
        // :: error: (dereference.of.nullable)
        map(s).get(keyFor(s)).toString();
        map(o).get(keyFor(o)).toString();
    }
}
