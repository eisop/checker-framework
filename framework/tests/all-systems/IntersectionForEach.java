import java.io.Serializable;
import java.util.List;
import java.util.RandomAccess;

public class IntersectionForEach {
    <T extends List<Integer> & RandomAccess> void listFirst(T t) {
        for (int x : t) {}
    }

    <T extends Serializable & Iterable<String>> void iterableLast(T t) {
        for (String s : t) {}
    }

    <T extends Iterable<String> & Serializable> void nested(List<? extends T> l) {
        for (T t : l) {
            for (String s : t) {}
        }
    }

    void cast(Object o) {
        for (Object x : (List<?> & RandomAccess) o) {}
    }
}
