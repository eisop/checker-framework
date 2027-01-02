// @below-java17-jdk-skip-test
// Like JdkPurity, for methods that are new in Java 17.

import org.checkerframework.dataflow.qual.SideEffectFree;

import java.util.Map;

public class JdkPurityJava17 {
    @SideEffectFree
    void copy(Map.Entry<String, String> entry, Map<String, String> map) {
        Map.Entry.copyOf(entry);
        // :: error: (purity.not.sideeffectfree.call)
        Map.copyOf(map);
    }
}
