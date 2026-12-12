// An array creation with a dimension of a type-variable type crashed the Index Checker.

public class EisopIssue2900 {
    <X extends Integer> int[] newArray(X x) {
        // :: error: (array.length.negative)
        return new int[x];
    }

    <X extends String> int length(X x) {
        return x.length();
    }
}
