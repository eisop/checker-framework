/*
 * @test
 * @summary A contract of a class from a class file is resolved from that class: it refers to an
 *          overload that is not accessible to the client, so it does not refine the public one.
 *
 * The library is compiled without and with the Nullness Checker. The source file of the library is
 * not available when the client is compiled: it is not named, and its path does not match its
 * package.
 *
 * @compile ../../../tests/nullness/EisopIssue3203PackageA.java
 * @compile/fail/ref=SeparateCompilation.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext ../../../tests/nullness/EisopIssue3203PackageB.java
 *
 * @compile -processor org.checkerframework.checker.nullness.NullnessChecker ../../../tests/nullness/EisopIssue3203PackageA.java
 * @compile/fail/ref=SeparateCompilation.out -XDrawDiagnostics -processor org.checkerframework.checker.nullness.NullnessChecker -Anomsgtext ../../../tests/nullness/EisopIssue3203PackageB.java
 */
