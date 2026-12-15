/*
 * @test
 * @summary The creation of an object of an interned class that is not immediately interned is
 * reported once, also when it is the value of an assignment or argument.
 *
 * @compile/fail/ref=InternedObjectCreationReportedOnce.out -XDrawDiagnostics -processor org.checkerframework.checker.interning.InterningChecker InternedObjectCreationReportedOnce.java
 */

import org.checkerframework.checker.interning.qual.InternMethod;
import org.checkerframework.checker.interning.qual.Interned;

public @Interned class InternedObjectCreationReportedOnce {
    InternedObjectCreationReportedOnce() {}

    @InternMethod
    @SuppressWarnings("interning:return") // a real intern method would look up a canonical object
    InternedObjectCreationReportedOnce intern() {
        return this;
    }

    static InternedObjectCreationReportedOnce m(Object o) {
        return null;
    }

    Object use() {
        Object a = new InternedObjectCreationReportedOnce();
        Object b = new InternedObjectCreationReportedOnce().intern();
        Object c = (new InternedObjectCreationReportedOnce()).intern();
        // The object passed to m is not interned, although m's result is.
        Object d = m(new InternedObjectCreationReportedOnce()).intern();
        m(new InternedObjectCreationReportedOnce());
        new InternedObjectCreationReportedOnce();
        return new InternedObjectCreationReportedOnce();
    }
}
