// When an inner class extends its outer class, `this.f` and `Outer.this.f` are different fields of
// different objects. A refinement or contract for one must not apply to the other. Every method
// below throws a NullPointerException when run as in main().

import org.checkerframework.checker.nullness.qual.EnsuresNonNull;
import org.checkerframework.checker.nullness.qual.EnsuresNonNullIf;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.nullness.qual.RequiresNonNull;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue2835InnerExtendsOuter {
    @Nullable Object f;

    @Pure
    @Nullable Object m() {
        return f;
    }

    class Inner extends EisopIssue2835InnerExtendsOuter {
        void outerThenThis() {
            if (EisopIssue2835InnerExtendsOuter.this.f != null) {
                // :: error: (dereference.of.nullable)
                this.f.toString();
            }
        }

        void outerThenImplicit() {
            if (EisopIssue2835InnerExtendsOuter.this.f != null) {
                // :: error: (dereference.of.nullable)
                f.toString();
            }
        }

        void implicitThenOuter() {
            if (f != null) {
                // :: error: (dereference.of.nullable)
                EisopIssue2835InnerExtendsOuter.this.f.toString();
            }
        }

        @EnsuresNonNull("EisopIssue2835InnerExtendsOuter.this.f")
        void ensOuter() {
            EisopIssue2835InnerExtendsOuter.this.f = new Object();
        }

        void ensOuterThenThis() {
            ensOuter();
            // :: error: (dereference.of.nullable)
            this.f.toString();
        }

        void ensOuterThenImplicit() {
            this.ensOuter();
            // :: error: (dereference.of.nullable)
            f.toString();
        }

        @RequiresNonNull("EisopIssue2835InnerExtendsOuter.this.f")
        void reqOuter() {
            EisopIssue2835InnerExtendsOuter.this.f.toString();
        }

        void reqOuterAfterThis() {
            if (f != null) {
                // :: error: (contracts.precondition.not.satisfied)
                reqOuter();
            }
        }

        @EnsuresNonNullIf(result = true, expression = "EisopIssue2835InnerExtendsOuter.this.m()")
        boolean hasOuter() {
            return EisopIssue2835InnerExtendsOuter.this.m() != null;
        }

        void hasOuterThenImplicit() {
            if (hasOuter()) {
                // :: error: (dereference.of.nullable)
                m().toString();
            }
        }

        void hasOuterThenThis() {
            if (hasOuter()) {
                // :: error: (dereference.of.nullable)
                this.m().toString();
            }
        }

        @EnsuresNonNull("f")
        void ensThis() {
            f = new Object();
        }

        void ensThisThenOuter() {
            ensThis();
            // :: error: (dereference.of.nullable)
            EisopIssue2835InnerExtendsOuter.this.f.toString();
        }
    }

    static void otherInner(EisopIssue2835InnerExtendsOuter.Inner i) {
        // `i.ensOuter()` refines the enclosing instance of `i`, not `i` itself.
        i.ensOuter();
        // :: error: (dereference.of.nullable)
        i.f.toString();
    }

    // The enclosing instance of the Inner part of an Inner3 is `other`, not
    // EisopIssue2835InnerExtendsOuter.this.
    class Inner3 extends Inner {
        Inner3(EisopIssue2835InnerExtendsOuter other) {
            other.super();
        }

        void ensOuterOfOther() {
            ensOuter();
            // :: error: (dereference.of.nullable)
            EisopIssue2835InnerExtendsOuter.this.f.toString();
        }
    }

    public static void main(String[] args) {
        EisopIssue2835InnerExtendsOuter o = new EisopIssue2835InnerExtendsOuter();
        Inner i = o.new Inner();
        o.f = new Object();
        i.outerThenThis();
    }
}
