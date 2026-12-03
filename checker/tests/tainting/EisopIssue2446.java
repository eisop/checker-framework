// The superclass of a class that extends an inner class of a generic superclass has the type
// argument of that superclass, also when the extends clause writes the enclosing type further out.

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;

class EisopIssue2446Generic<V> {
    V f;

    EisopIssue2446Generic(V v) {
        f = v;
    }

    class Inner {
        V get() {
            return f;
        }
    }

    class Mid {
        class Deep {
            V get() {
                return f;
            }
        }
    }
}

public class EisopIssue2446 extends EisopIssue2446Generic<@Untainted String> {
    EisopIssue2446(@Untainted String s) {
        super(s);
    }

    class SubInner extends Inner {
        @Untainted String get2() {
            return get();
        }
    }

    class SubMid extends Mid {
        class Written extends EisopIssue2446Generic<@Tainted String>.Mid.Deep {
            Written(EisopIssue2446Generic<@Tainted String>.Mid m) {
                m.super();
            }

            @Untainted String get2() {
                // :: error: (return.type.incompatible)
                return get();
            }
        }
    }

    static class Tainted2 extends EisopIssue2446Generic<@Tainted String> {
        Tainted2(@Tainted String s) {
            super(s);
        }

        class SubInner2 extends Inner {
            @Untainted String get2() {
                // :: error: (return.type.incompatible)
                return get();
            }
        }
    }
}
