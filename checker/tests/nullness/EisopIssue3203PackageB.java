package eisopissue3203.app;

import eisopissue3203.lib.EisopIssue3203PackageA;

/** In this package, `find(s)` and `find(i)` call `find(Object)`, which the contracts do not. */
class EisopIssue3203PackageB {
    void postcondition(EisopIssue3203PackageA f, String s, Integer i) {
        f.ensure(s);
        // :: error: (dereference.of.nullable)
        f.find(s).toString();
        f.ensure(i);
        // :: error: (dereference.of.nullable)
        f.find(i).toString();
        f.ensureGet(s);
    }

    void conditional(EisopIssue3203PackageA f, String s) {
        if (f.has(s)) {
            // :: error: (dereference.of.nullable)
            f.find(s).toString();
        }
    }
}
