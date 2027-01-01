// The type of a field that names a hidden member cannot be expressed in the subclass. Two such
// fields are not known to have the same type, so a value of one must not be assigned to the other.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class EisopIssue3106Assignment {
    static class Base {
        final Map<String, String> map = new HashMap<>();
        List<@KeyFor("map") String> keys = new ArrayList<>();

        @KeyFor("map") String key;

        Base(String s) {
            map.put(s, s);
            key = s;
        }

        void run() {
            map.get(key).toString();
            for (String k : keys) {
                map.get(k).toString();
            }
        }

        void sameObject() {
            keys = this.keys;
            key = this.key;
        }
    }

    static class Sub extends Base {
        final Map<String, String> map = new HashMap<>();

        Sub(String s) {
            super(s);
        }

        void unqualified(Sub other) {
            // :: error: (expression.unparsable.type.invalid)
            key = other.key;
        }

        void qualified(Sub other) {
            // :: error: (expression.unparsable.type.invalid)
            this.key = other.key;
        }

        void unqualifiedTypeArgument(Sub other) {
            // :: error: (expression.unparsable.type.invalid)
            keys = other.keys;
        }

        void qualifiedTypeArgument(Sub other) {
            // :: error: (expression.unparsable.type.invalid)
            this.keys = other.keys;
        }

        // Reading a field whose primary annotation cannot be expressed is allowed.
        void read(Sub other) {
            key.toString();
            other.key.toString();
        }
    }

    // The annotation is on the component type of the array.
    static class ArrayBase {
        final Map<String, String> map = new HashMap<>();

        @KeyFor("map") String[] keys = new String[0];
    }

    static class ArrayNotHidden extends ArrayBase {
        void write(String s) {
            if (map.containsKey(s)) {
                keys[0] = s;
                this.keys[0] = s;
            }
            map.get(keys[0]).toString();
            map.get(this.keys[0]).toString();
        }
    }

    static class ArrayHidden extends ArrayBase {
        final Map<String, String> map = new HashMap<>();

        void unqualified(String s) {
            if (map.containsKey(s)) {
                // `s` is a key of ArrayHidden.map, not of ArrayBase.map.
                // :: error: (expression.unparsable.type.invalid)
                // :: error: (assignment.type.incompatible)
                keys[0] = s;
            }
        }

        void qualified(String s) {
            if (map.containsKey(s)) {
                // :: error: (expression.unparsable.type.invalid)
                // :: error: (assignment.type.incompatible)
                this.keys[0] = s;
            }
        }

        void otherObject(ArrayHidden other) {
            // :: error: (expression.unparsable.type.invalid)
            this.keys[0] = other.keys[0];
        }
    }

    // The annotation is on the array itself, so it is not a requirement for its elements.
    static class ArrayPrimaryBase {
        final Map<Object, String> map = new HashMap<>();
        String @KeyFor("map") [] array;

        ArrayPrimaryBase(String @KeyFor("this.map") [] array) {
            this.array = array;
        }
    }

    static class ArrayPrimaryHidden extends ArrayPrimaryBase {
        final Map<Object, String> map = new HashMap<>();

        ArrayPrimaryHidden(String[] array) {
            // :: error: (argument.type.incompatible)
            super(array);
        }

        void elements(ArrayPrimaryHidden other) {
            array[0] = other.array[0];
            this.array[0] = other.array[0];
        }

        void assign(ArrayPrimaryHidden other) {
            // :: error: (expression.unparsable.type.invalid)
            array = other.array;
        }
    }

    // The declared type of the field has no annotation; the type argument of the superclass
    // contributes it. It names the map of Generic, which GenericSub inherits.
    static class Generic<@KeyForBottom T> {
        final Map<String, String> map = new HashMap<>();
        List<T> keys = new ArrayList<>();

        void declaringClass(Generic<T> other, T key) {
            keys.add(key);
            keys.addAll(other.keys);
            this.keys.addAll(other.keys);
        }
    }

    static class GenericSub extends Generic<@KeyFor("map") String> {
        void notHidden(String s) {
            if (map.containsKey(s)) {
                keys.add(s);
                this.keys.add(s);
            }
            for (String k : keys) {
                map.get(k).toString();
            }
            for (String k : this.keys) {
                map.get(k).toString();
            }
        }
    }

    static class GenericHidden extends GenericSub {
        final Map<String, String> map = new HashMap<>();

        void unqualified(String s) {
            if (map.containsKey(s)) {
                // `s` is a key of GenericHidden.map, not of Generic.map.
                // :: error: (expression.unparsable.type.invalid)
                // :: error: (argument.type.incompatible)
                keys.add(s);
            }
        }

        void qualified(String s) {
            if (map.containsKey(s)) {
                // :: error: (expression.unparsable.type.invalid)
                // :: error: (argument.type.incompatible)
                this.keys.add(s);
            }
        }

        void otherObject(GenericHidden other) {
            // :: error: (expression.unparsable.type.invalid)
            this.keys.addAll(other.keys);
        }
    }
}
