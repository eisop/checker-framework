/*
 * @test
 * @summary Test that invariant.cast.unsafe prints its types as the other type errors do, with
 * bounds only if needed to tell them apart.
 *
 * @compile/fail/ref=InvariantCastMessage.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker InvariantCastMessage.java
 */

import org.checkerframework.checker.tainting.qual.Tainted;
import org.checkerframework.checker.tainting.qual.Untainted;
import org.checkerframework.framework.qual.HasQualifierParameter;

public class InvariantCastMessage {
    @HasQualifierParameter(Tainted.class)
    static class Buffer {}

    Object cast(@Untainted Buffer untaintedBuf) {
        return (@Tainted Buffer) untaintedBuf;
    }

    <T extends @Tainted Buffer> Object castTypeVariableUse(@Untainted T t) {
        return (@Tainted T) t;
    }

    <T extends @Untainted Buffer> Object castTypeVariable(T t) {
        return (@Tainted Buffer) t;
    }
}
