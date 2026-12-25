// An enum E inherits Comparable<E> from its superclass Enum<E>, which is not written.

import org.checkerframework.checker.tainting.qual.Untainted;

class InheritedTypeArguments {
    interface UntaintedComparable<T> extends Comparable<@Untainted T> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    enum E implements UntaintedComparable<E> {}

    // The enum has a constant with a class body.
    // :: error: (declaration.inconsistent.supertype.arguments)
    enum EWithBody implements UntaintedComparable<EWithBody> {
        A {}
    }

    // The superclass is written.
    abstract static class TaintedSuper implements Comparable<String> {}

    interface UntaintedStrings extends Comparable<@Untainted String> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    abstract static class Sub extends TaintedSuper implements UntaintedStrings {}

    interface Marker {}

    enum Consistent implements Marker {}

    interface TaintedComparable<T> extends Comparable<T> {}

    enum ConsistentComparable implements TaintedComparable<ConsistentComparable> {}
}
