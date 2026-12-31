/*
 * @test
 *
 * @summary Test that -AonlyAnnotatedFor=false and -AassumeKeyFor=false turn off options that
 * -Amode=jspecify enables.  All compilations turn off the permissive defaults of the mode for
 * code that is not annotated for the checker, which would hide the error there.
 *
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Amode=jspecify -AusePermissiveDefaultsForUncheckedCode=-source -Anomsgtext ModeOptionsOff.java
 * @compile/fail/ref=ModeOptionsOffOnlyAnnotatedFor.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Amode=jspecify -AusePermissiveDefaultsForUncheckedCode=-source -AonlyAnnotatedFor=false -Anomsgtext ModeOptionsOff.java
 * @compile/fail/ref=ModeOptionsOffAssumeKeyFor.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Amode=jspecify -AusePermissiveDefaultsForUncheckedCode=-source -AassumeKeyFor=false -Anomsgtext ModeOptionsOff.java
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
