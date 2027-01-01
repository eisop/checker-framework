// The map that the type of `keys` names cannot be named for a receiver other than `this`. The type
// argument can be a requirement, so each access is an error, as for a call of `getKeys()`.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.dataflow.qual.Pure;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

class FieldTypeArgumentOfOtherInstance {
    final Map<String, String> map = new HashMap<>();

    class Inner {
        final List<@KeyFor("map") String> keys = new ArrayList<>();

        @KeyFor("map") String key;

        Inner(@KeyFor("map") String key) {
            this.key = key;
        }

        @Pure
        List<@KeyFor("map") String> getKeys() {
            return keys;
        }

        void ownKeys() {
            for (String k : keys) {
                map.get(k).toString();
            }
            this.keys.add(this.key);
            getKeys().addAll(keys);
        }
    }

    // `j` can have another enclosing instance than `i`, so this can add keys of another map.
    void add(Inner i, Inner j) {
        // :: error: (expression.unparsable.type.invalid)
        // :: error: (expression.unparsable.type.invalid)
        j.keys.addAll(i.keys);
        // :: error: (expression.unparsable.type.invalid)
        // :: error: (expression.unparsable.type.invalid)
        j.getKeys().addAll(i.getKeys());
    }

    void read(Inner i) {
        // :: error: (expression.unparsable.type.invalid)
        i.keys.size();
        // :: error: (expression.unparsable.type.invalid)
        i.getKeys().size();
        // The primary annotation of a field that is only read is not a requirement.
        i.key.toString();
        // :: error: (dereference.of.nullable)
        map.get(i.key).toString();
    }
}
