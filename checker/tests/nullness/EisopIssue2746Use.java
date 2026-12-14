// With EisopIssue2746Lib.java: the types of members declared in another compilation unit with the
// simple name of an inherited member class have the annotated superclass as enclosing type.

public class EisopIssue2746Use extends EisopIssue2746Lib {
    @Override
    public void param(Inner p) {
        p.set(null);
    }

    @Override
    public Inner ret() {
        return new Inner();
    }

    void use(EisopIssue2746Lib s) {
        s.param(new Inner());
        s.param(s.ret());
        Inner i = s.ret();
        Inner j = s.field;
        s.field = new Inner();
        // :: error: (dereference.of.nullable)
        s.ret().get().length();
        // :: error: (dereference.of.nullable)
        s.field.get().length();
    }
}
