/*
 * @test
 *
 * @summary Test that -AonlyAnnotatedFor=false and -AassumeKeyFor=false turn off options that
 * -Amode=jspecify enables.  The mode also uses permissive defaults for code that is not annotated
 * for the checker, which would hide the error there.
 *
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Amode=jspecify -Anomsgtext ModeOptionsOff.java
 * @compile/fail/ref=ModeOptionsOffOnlyAnnotatedFor.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Amode=jspecify -AonlyAnnotatedFor=false -AusePermissiveDefaultsForUncheckedCode=-source -Anomsgtext ModeOptionsOff.java
 * @compile/fail/ref=ModeOptionsOffAssumeKeyFor.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Amode=jspecify -AassumeKeyFor=false -Anomsgtext ModeOptionsOff.java
 */

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.qual.AnnotatedFor;

import java.util.Map;

public class ModeOptionsOff {
    void notAnnotatedFor(@Nullable Object o) {
        o.toString();
    }

    @AnnotatedFor("nullness")
    static class Annotated {
        void get(Map<String, Object> m, String k) {
            m.get(k).toString();
        }
    }
}
