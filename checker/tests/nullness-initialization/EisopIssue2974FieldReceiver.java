// The receiver of an unqualified use of a private field in an inner class that extends the class
// that declares it is `Outer.this`, which is initialized, not the `this` of the inner class. The
// same holds for a field that a superclass of the inner class hides.

import org.checkerframework.checker.initialization.qual.UnknownInitialization;

public class EisopIssue2974FieldReceiver {
    private Object pf = "";

    Object f = "";

    class Inner extends EisopIssue2974FieldReceiver {
        void m(@UnknownInitialization Inner this) {
            pf.toString();
            // :: error: (dereference.of.nullable)
            f.toString();
        }
    }

    static class Hiding extends EisopIssue2974FieldReceiver {
        private Object f = "";
    }

    class HidingInner extends Hiding {
        void m(@UnknownInitialization HidingInner this) {
            f.toString();
        }
    }
}
