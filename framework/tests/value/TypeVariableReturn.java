import org.checkerframework.common.value.qual.IntVal;

// A use of a type variable without a Value qualifier is a valid type, so the checks that
// compare it, such as the return check, are done.
public class TypeVariableReturn {
    <T extends Integer> T wrong(@IntVal(2) T b) {
        // :: error: (return.type.incompatible)
        return b;
    }

    <T extends Integer> T fine(T a) {
        return a;
    }

    <X extends Integer> @IntVal(3) int unboxed(X x) {
        // :: error: (return.type.incompatible)
        return x;
    }
}
