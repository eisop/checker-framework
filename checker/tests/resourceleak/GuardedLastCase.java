// @below-java21-jdk-skip-test

// The last case of an exhaustive switch has a guard. If it does not match, the switch throws a
// MatchException, which is not reported as a resource leak, as for an unguarded last case.

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

public class GuardedLastCase {
    sealed interface Kind permits KindA, KindB {}

    record KindA() implements Kind {}

    record KindB() implements Kind {}

    record KindBox(Kind kind) {}

    void guardedLast(KindBox box, boolean b) throws IOException {
        InputStream in = new FileInputStream("f");
        switch (box) {
            case KindBox(KindA a) -> {}
            case KindBox(KindB kb) -> {}
            case KindBox kb when b -> {}
        }
        in.close();
    }

    int guardedLastExpression(KindBox box, boolean b) throws IOException {
        InputStream in = new FileInputStream("f");
        int r =
                switch (box) {
                    case KindBox(KindA a) -> 1;
                    case KindBox(KindB kb) -> 2;
                    case KindBox kb when b -> 3;
                };
        in.close();
        return r;
    }

    void unguardedLast(KindBox box) throws IOException {
        InputStream in = new FileInputStream("f");
        switch (box) {
            case KindBox(KindA a) -> {}
            case KindBox(KindB kb) -> {}
            case KindBox kb -> {}
        }
        in.close();
    }
}
