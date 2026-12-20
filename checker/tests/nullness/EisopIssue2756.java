// A lambda that returns a wildcard-parameterized JDK type, whose captured type variable has
// qualifiers in the KeyFor hierarchy.

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collector;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class EisopIssue2756 {
    static Collector<Object, ?, List<Object>> mk() {
        throw new Error();
    }

    Object explicit(Stream<String> s) {
        return s.map(x -> mk());
    }

    Object toList(Stream<String> s) {
        return s.map(x -> Collectors.toList());
    }

    Object groupingBy(Stream<String> s) {
        return s.map(x -> Collectors.groupingBy((String e) -> e.length()));
    }

    Object optional(Optional<String> o) {
        return o.map(x -> Collectors.toList());
    }

    Map<Integer, List<String>> collect(Stream<String> s) {
        return s.collect(Collectors.groupingBy(String::length));
    }
}
