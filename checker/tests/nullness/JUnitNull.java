// Tests that the `@StubFiles({"junit-assertions.astub"})` in the Nullness Checker works correctly.

import org.checkerframework.checker.nullness.qual.Nullable;
import org.junit.jupiter.api.Assertions;

class JUnitNull {
    {
        Assertions.assertEquals(null, "dummy");
    }

    @Nullable String name;

    // `assertNotNull` has no side effects.
    void assertNotNull(Object o) {
        if (name != null) {
            Assertions.assertNotNull(o);
            Assertions.assertNotNull(o, "message");
            Assertions.assertNotNull(o, () -> "message");
            name.length();
        }
    }
}
