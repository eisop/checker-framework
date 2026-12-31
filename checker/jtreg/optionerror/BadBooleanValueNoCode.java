/*
 * @test
 *
 * @summary Test that an invalid value of an on/off option is reported if the program has no code
 * that the option would affect.
 *
 * @compile/fail/ref=BadBooleanValuePermitInitializationLeak.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -ApermitInitializationLeak=x BadBooleanValueNoCode.java
 * @compile/fail/ref=BadBooleanValuePermitStaticOwning.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -ApermitStaticOwning=x BadBooleanValueNoCode.java
 * @compile/fail/ref=BadBooleanValueCountMustCall.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AcountMustCall=x BadBooleanValueNoCode.java
 * @compile/fail/ref=BadBooleanValueNoLightweightOwnership.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AnoLightweightOwnership=x BadBooleanValueNoCode.java
 * @compile/fail/ref=BadBooleanValueCountFrameworkBuildCalls.out -XDrawDiagnostics -processor org.checkerframework.checker.calledmethods.CalledMethodsChecker -AcountFrameworkBuildCalls=x BadBooleanValueNoCode.java
 * @compile/fail/ref=BadBooleanValueCountFrameworkBuildCalls.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AcountFrameworkBuildCalls=x BadBooleanValueNoCode.java
 */

@interface BadBooleanValueNoCode {}
