// Parentheses around the receiver of ifPresent do not prevent the refinement in the lambda.

import java.util.Optional;

public class ParenthesizedExpression {
    @SuppressWarnings("optional.parameter")
    void ifPresent(Optional<String> o) {
        (o).ifPresent(x -> o.get());
    }
}
