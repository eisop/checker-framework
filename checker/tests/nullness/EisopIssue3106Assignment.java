// The type of a field that names a hidden member cannot be expressed in the subclass. Two such
// fields are not known to have the same type, so a value of one must not be assigned to the other.

import org.checkerframework.checker.nullness.qual.KeyFor;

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
}
