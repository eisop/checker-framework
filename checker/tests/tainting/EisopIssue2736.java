// A method reference with super or this to a member inherited from a raw supertype.

import java.util.stream.Stream;

@SuppressWarnings({"rawtypes", "unchecked"})
public class EisopIssue2736 {
    static class Box<T> {
        public T pick(T a) {
            return a;
        }
    }

    static class RawSub extends Box {
        void m(Stream<String> ss) {
            ss.map(super::pick);
            ss.map(this::pick);
        }
    }
}
