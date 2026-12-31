/*
 * @test
 *
 * @summary Test that the value of -AdisableReturnsReceiver decides whether the Returns Receiver
 * Checker is a subchecker.
 *
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.calledmethods.CalledMethodsChecker -Anomsgtext ReturnsReceiverValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.calledmethods.CalledMethodsChecker -Anomsgtext -AdisableReturnsReceiver=false ReturnsReceiverValue.java
 * @compile -XDrawDiagnostics -processor org.checkerframework.checker.calledmethods.CalledMethodsChecker -Anomsgtext -AdisableReturnsReceiver=off ReturnsReceiverValue.java
 * @compile/fail/ref=ReturnsReceiverValue.out -XDrawDiagnostics -processor org.checkerframework.checker.calledmethods.CalledMethodsChecker -Anomsgtext -AdisableReturnsReceiver ReturnsReceiverValue.java
 * @compile/fail/ref=ReturnsReceiverValue.out -XDrawDiagnostics -processor org.checkerframework.checker.calledmethods.CalledMethodsChecker -Anomsgtext -AdisableReturnsReceiver=true ReturnsReceiverValue.java
 * @compile/fail/ref=ReturnsReceiverValue.out -XDrawDiagnostics -processor org.checkerframework.checker.calledmethods.CalledMethodsChecker -Anomsgtext -AdisableReturnsReceiver=on ReturnsReceiverValue.java
 */

import org.checkerframework.checker.calledmethods.qual.CalledMethods;
import org.checkerframework.common.returnsreceiver.qual.This;

public class ReturnsReceiverValue {
    void build(@CalledMethods("a") ReturnsReceiverValue this) {}

    @This ReturnsReceiverValue a() {
        return this;
    }

    static void test() {
        new ReturnsReceiverValue().a().build();
    }
}
