// @below-java17-jdk-skip-test

// A static member of an inner or local class is referred to by the name of the class, without the
// type parameters of the class or of an enclosing class.

import java.util.HashMap;
import java.util.Map;

public class StaticFieldOfInnerClass<K> {
    static final Map<String, Integer> map = new HashMap<>();

    class Generic<V> {
        static final Map<String, Integer> map = new HashMap<>();

        void m() {
            map.keySet().forEach(s -> map.get(s).toString());
            // :: error: (dereference.of.nullable)
            map.keySet().forEach(s -> StaticFieldOfInnerClass.map.get(s).toString());
        }
    }

    void localClass() {
        class Local<V> {
            static final Map<String, Integer> map = new HashMap<>();

            void m() {
                map.keySet().forEach(s -> map.get(s).toString());
                map.keySet().forEach(s -> Local.map.get(s).toString());
                // :: error: (dereference.of.nullable)
                map.keySet().forEach(s -> StaticFieldOfInnerClass.map.get(s).toString());
            }
        }
    }

    class Plain {
        static final Map<String, Integer> map = new HashMap<>();

        void m() {
            map.keySet().forEach(s -> map.get(s).toString());
            // :: error: (dereference.of.nullable)
            map.keySet().forEach(s -> StaticFieldOfInnerClass.map.get(s).toString());
        }
    }
}
