/*
 * @test
 *
 * @summary Test that an invalid value of an on/off option is reported if another option, or the
 * checker, already decides what the option decides.
 *
 * @compile/fail/ref=BadBooleanValuePrintAllQualifiers.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AprintVerboseGenerics -AprintAllQualifiers=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValuePrintAllQualifiers.out -XDrawDiagnostics -processor org.checkerframework.checker.units.UnitsChecker -AprintAllQualifiers=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValueAssumePure.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumeSideEffectFree -AassumeDeterministic -AassumePure=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValueAssumeSideEffectFree.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumePure -AassumeSideEffectFree=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValueAssumeDeterministic.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -AassumePure -AassumeDeterministic=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValueConcurrentSemantics.out -XDrawDiagnostics -processor org.checkerframework.checker.lock.LockChecker -AconcurrentSemantics=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValueBinaryStubDiffCheck.out -XDrawDiagnostics -processor org.checkerframework.checker.tainting.TaintingChecker -Aignorejdkastub -AbinaryStubDiffCheck=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValueDisableReturnsReceiver.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AdisableReturnsReceiver=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValueDisableReturnsReceiver.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AenableReturnsReceiverForRlc=false -AdisableReturnsReceiver=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValueDisableReturnsReceiver.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AenableReturnsReceiverForRlc=true -AdisableReturnsReceiver=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValueEnableReturnsReceiverForRlc.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AdisableReturnsReceiver=false -AenableReturnsReceiverForRlc=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValueEnableReturnsReceiverForRlc.out -XDrawDiagnostics -processor org.checkerframework.checker.resourceleak.ResourceLeakChecker -AdisableReturnsReceiver=true -AenableReturnsReceiverForRlc=x BadBooleanValueCombined.java
 * @compile/fail/ref=BadBooleanValue10.out -XDrawDiagnostics -processor org.checkerframework.common.value.ValueChecker -AresolveReflection=x BadBooleanValueCombined.java
 */

public class BadBooleanValueCombined {}
