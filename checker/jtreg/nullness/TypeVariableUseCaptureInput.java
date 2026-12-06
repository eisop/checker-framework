import org.checkerframework.checker.nullness.qual.Nullable;

import java.util.List;

public class TypeVariableUseCaptureInput {
    void capture(List<? extends @Nullable Object> list) {
        list.add(null);
    }
}
