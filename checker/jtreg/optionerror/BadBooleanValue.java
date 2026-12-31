/*
 * @test
 *
 * @summary Test that an on/off option accepts only the values true, on, false, and off, whether it is
 * read when the checker starts, when a type factory is created, or when a message is printed.
 *
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumePure BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumePure=true BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumePure=on BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumePure=false BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumePure=off BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumePure= BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AresolveReflection BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AresolveReflection=true BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AresolveReflection=on BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AresolveReflection=false BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AresolveReflection=off BadBooleanValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AresolveReflection=debug BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue1.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumePure=flase BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue2.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumePure=TRUE BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue4.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -Anomsgtext=1 BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue5.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AnoPrintErrorStack=no BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue6.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -Awarns=yes BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue7.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AstoreInBytecode=0 BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue8.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AstubWarnIfNotFound=x BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue9.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumeAssertionsAreEnabled=x BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue10.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AresolveReflection=x BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue11.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AnoJreVersionCheck=x BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue12.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AassumeKeyFor=x BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue13.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Amode=jspecify -AassumeInitialized=x BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue14.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AenableReturnsReceiverForRlc=x BadBooleanValue.java
 * @compile/fail/ref=BadBooleanValue15.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -AconservativeArgumentNullnessAfterInvocation=x BadBooleanValue.java
 */

public class BadBooleanValue {}
