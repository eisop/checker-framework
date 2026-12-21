// A field with package access is not inherited by a class in another package, so an unqualified
// use of one in an inner class whose superclass is in another package has the receiver
// `Outer.this`, which is initialized. A protected field is inherited, so its receiver is the
// `this` of the inner class. See also EisopIssue2974FieldPackageB.java.

package eisopissue2974fielda;

import org.checkerframework.checker.initialization.qual.UnknownInitialization;

public class EisopIssue2974FieldPackageA {
    Object packageField = "";

    protected Object protectedField = "";

    public class Inner extends eisopissue2974fieldb.EisopIssue2974FieldPackageB {
        void m(@UnknownInitialization Inner this) {
            packageField.toString();
            // :: error: (dereference.of.nullable)
            protectedField.toString();
        }
    }
}
