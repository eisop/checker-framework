// A private method is not inherited, so the receiver of an unqualified call of one in an inner
// class
// that extends the class that declares it is `Outer.this`, which is initialized, not `this`.

public class EisopIssue2974Receiver {
    Object g = "";

    private void pm() {}

    void m() {}

    class Inner extends EisopIssue2974Receiver {
        Object h;

        Inner() {
            super();
            pm();
            // :: error: (initialization.method.invocation.invalid)
            m();
            h = "";
        }
    }
}
