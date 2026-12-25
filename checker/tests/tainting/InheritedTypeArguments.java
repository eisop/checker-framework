// An enum E inherits Comparable<E> from its superclass Enum<E>, which is not written.

import org.checkerframework.checker.tainting.qual.Untainted;

class InheritedTypeArguments {
    interface UntaintedComparable<T> extends Comparable<@Untainted T> {}

    // :: error: (declaration.inconsistent.supertype.arguments)
    enum E implements UntaintedComparable<E> {}

    interface Marker {}

    enum Consistent implements Marker {}

    interface TaintedComparable<T> extends Comparable<T> {}

    enum ConsistentComparable implements TaintedComparable<ConsistentComparable> {}
}
