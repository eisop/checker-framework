// @below-java21-jdk-skip-test

// Only a dependent type annotation in the declaration of a record component is viewpoint-adapted
// to a record pattern. One in a type argument of the matched value already refers to the context
// of the pattern, also if a component of the record has the name that it uses.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class RecordPatternTypeArgumentExpression {
    record Pair<@KeyForBottom T>(Map<String, Integer> map, T value) {}

    record Items<@KeyForBottom T>(Map<String, Integer> map, List<List<T>> items) {}

    // The type of `both` has an annotation of the declaration and one of the type argument.
    record Both<@KeyForBottom T>(
            Map<String, Integer> map, Map<@KeyFor("map") String, List<T>> both) {}

    record DeclaredOnVariable<@KeyForBottom T>(Map<T, Integer> map, @KeyFor("map") T key) {}

    record Wrapper<@KeyForBottom T>(Pair<T> pair) {}

    record Outer(Map<String, Integer> map, Pair<List<@KeyFor("map") String>> pair) {}

    final Map<String, Integer> map = new HashMap<>();
    final Map<String, Integer> noComponent = new HashMap<>();

    void typeArgument(Pair<List<@KeyFor("this.map") String>> pair) {
        if (pair instanceof Pair(var m, var keys)) {
            for (String k : keys) {
                this.map.get(k).toString();
                // :: error: (dereference.of.nullable)
                m.get(k).toString();
            }
        }
    }

    void primary(Pair<@KeyFor("this.map") String> pair) {
        if (pair instanceof Pair(var m, var k)) {
            this.map.get(k).toString();
            // :: error: (dereference.of.nullable)
            m.get(k).toString();
        }
    }

    // No component has the name that the annotation uses.
    void noComponent(Pair<List<@KeyFor("this.noComponent") String>> pair) {
        if (pair instanceof Pair(var m, var keys)) {
            for (String k : keys) {
                noComponent.get(k).toString();
                // :: error: (dereference.of.nullable)
                m.get(k).toString();
            }
        }
    }

    void parameter(Map<String, Integer> p, Pair<List<@KeyFor("#1") String>> pair) {
        if (pair instanceof Pair(var m, var keys)) {
            for (String k : keys) {
                p.get(k).toString();
            }
        }
    }

    // An annotation that refers to the component `map` could not be expressed here, because `m` is
    // reassigned.
    void reassigned(Pair<List<@KeyFor("this.map") String>> pair) {
        if (pair instanceof Pair(var m, var keys)) {
            m = noComponent;
            for (String k : keys) {
                this.map.get(k).toString();
                // :: error: (dereference.of.nullable)
                m.get(k).toString();
            }
        }
    }

    void nestedTypeVariable(Items<@KeyFor("this.map") String> i) {
        if (i instanceof Items(var m, var items)) {
            for (List<@KeyFor("this.map") String> list : items) {
                for (String k : list) {
                    this.map.get(k).toString();
                    // :: error: (dereference.of.nullable)
                    m.get(k).toString();
                }
            }
        }
    }

    void both(Both<@KeyFor("this.map") String> b) {
        if (b instanceof Both(var m, var both)) {
            for (String declared : both.keySet()) {
                m.get(declared).toString();
                // :: error: (dereference.of.nullable)
                this.map.get(declared).toString();
            }
            for (List<@KeyFor("this.map") String> list : both.values()) {
                for (String substituted : list) {
                    this.map.get(substituted).toString();
                    // :: error: (dereference.of.nullable)
                    m.get(substituted).toString();
                }
            }
        }
    }

    // The annotation on the use of the type variable replaces that of the type argument.
    void declaredOnVariable(DeclaredOnVariable<@KeyFor("this.map") String> d) {
        if (d instanceof DeclaredOnVariable(var m, var k)) {
            m.get(k).toString();
            // :: error: (dereference.of.nullable)
            this.map.get(k).toString();
        }
    }

    void nestedRecord(Wrapper<List<@KeyFor("this.map") String>> w) {
        if (w instanceof Wrapper(Pair(var m, var keys))) {
            for (String k : keys) {
                this.map.get(k).toString();
                // :: error: (dereference.of.nullable)
                m.get(k).toString();
            }
        }
    }

    // The annotation in the declaration of Outer refers to the variable for Outer.map, not to the
    // one for Pair.map.
    void outerRecord(Outer o) {
        if (o instanceof Outer(var outerMap, Pair(var m, var keys))) {
            for (String k : keys) {
                outerMap.get(k).toString();
                // :: error: (dereference.of.nullable)
                m.get(k).toString();
            }
        }
    }

    void caseLabel(Pair<List<@KeyFor("this.map") String>> pair) {
        switch (pair) {
            case Pair(var m, var keys) -> {
                for (String k : keys) {
                    this.map.get(k).toString();
                    // :: error: (dereference.of.nullable)
                    m.get(k).toString();
                }
            }
        }
    }

    // Written type arguments get the annotations of the matched value, which are not adapted.
    void written(Pair<List<@KeyFor("this.map") String>> pair) {
        if (pair instanceof Pair<List<String>>(var m, var keys)) {
            for (String k : keys) {
                this.map.get(k).toString();
                // :: error: (dereference.of.nullable)
                m.get(k).toString();
            }
        }
    }

    void writtenWildcard(Pair<List<@KeyFor("this.map") String>> pair) {
        if (pair instanceof Pair<? extends List<? extends String>>(var m, var keys)) {
            for (String k : keys) {
                this.map.get(k).toString();
                // :: error: (dereference.of.nullable)
                m.get(k).toString();
            }
        }
    }

    void writtenBoth(Both<@KeyFor("this.map") String> b) {
        if (b instanceof Both<String>(var m, var both)) {
            for (String declared : both.keySet()) {
                m.get(declared).toString();
                // :: error: (dereference.of.nullable)
                this.map.get(declared).toString();
            }
            for (var list : both.values()) {
                for (String substituted : list) {
                    this.map.get(substituted).toString();
                    // :: error: (dereference.of.nullable)
                    m.get(substituted).toString();
                }
            }
        }
    }
}
