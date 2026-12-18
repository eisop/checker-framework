// A member with package access is not inherited by a class in another package, so an unqualified
// use of one in an inner class whose superclass is in another package has the receiver
// `Outer.this`. See also EisopIssue2974PackageB.java.

package eisopissue2974a;

import org.checkerframework.checker.initialization.qual.UnknownInitialization;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.qual.Pure;

public class EisopIssue2974PackageA {
    @Nullable Object f;

    Object packageField = "";

    protected Object protectedField = "";

    @Pure
    @Nullable Object pm() {
        return f;
    }

    @Pure
    protected @Nullable Object protectedPm() {
        return f;
    }

    public class Inner extends eisopissue2974b.EisopIssue2974PackageB {
        // The receiver of the field with package access is EisopIssue2974PackageA.this, which is
        // initialized; that of the protected field is the `this` of Inner.
        void fieldReceivers(@UnknownInitialization Inner this) {
            packageField.toString();
            // :: error: (dereference.of.nullable)
            protectedField.toString();
        }

        // A protected member is inherited from a class in another package, so the receiver of an
        // unqualified use is the `this` of Inner, not EisopIssue2974PackageA.this.
        void protectedImplicitThenOuter() {
            if (protectedPm() != null) {
                // :: error: (dereference.of.nullable)
                EisopIssue2974PackageA.this.protectedPm().toString();
            }
        }

        void protectedOuterThenImplicit() {
            if (EisopIssue2974PackageA.this.protectedPm() != null) {
                // :: error: (dereference.of.nullable)
                protectedPm().toString();
            }
        }

        void implicitThenOuter() {
            if (pm() != null) {
                EisopIssue2974PackageA.this.pm().toString();
            }
        }

        void outerThenImplicit() {
            if (EisopIssue2974PackageA.this.pm() != null) {
                pm().toString();
            }
        }

        void field() {
            if (f != null) {
                EisopIssue2974PackageA.this.f.toString();
            }
        }
    }
}
