/*
 * @test
 * @summary An annotation on a reference to a type variable within its own bound, read from a class
 * file, applies to that reference only.
 *
 * @compile ../recursiveTypeVarLib/RecLib.java
 * @compile/fail/ref=RecursiveTypeVarFromClassFile.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext RecursiveTypeVarFromClassFile.java
 */

import recursiveTypeVarLib.RecLib;

public class RecursiveTypeVarFromClassFile {
    void node(RecLib.Node<?> n) {
        n.get().hashCode();
        n.get().b.hashCode();
    }

    void both(RecLib.Both<?> b) {
        b.get().hashCode();
        b.get().first.hashCode();
        b.get().second.hashCode();
        b.get().second.second.hashCode();
    }

    void arr(RecLib.Arr<?> a) {
        a.get().b[0].hashCode();
    }

    void two(RecLib.Two<?, ?> t) {
        t.u().hashCode();
        t.u().b.hashCode();
    }

    <M extends RecLib.Pair<M, @org.checkerframework.checker.nullness.qual.Nullable M>> void meth(
            M m) {
        RecLib.meth(m).first.hashCode();
        RecLib.meth(m).second.hashCode();
    }
}
