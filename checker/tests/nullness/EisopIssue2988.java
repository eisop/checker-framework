// A local variable whose type is a type variable with a @KeyForBottom lower bound keeps that lower
// bound.

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.KeyForBottom;

import java.util.HashMap;
import java.util.Map;

class EisopIssue2988<@KeyForBottom T> {
    T local(T p) {
        T r = p;
        return r;
    }

    static <@KeyForBottom U> U method(U p) {
        U r = p;
        return r;
    }

    static Map<String, Integer> m = new HashMap<>();

    static void use(@KeyFor("EisopIssue2988.m") String k) {
        @KeyFor("EisopIssue2988.m") String s = new EisopIssue2988<@KeyFor("EisopIssue2988.m") String>().local(k);
        s = EisopIssue2988.<@KeyFor("EisopIssue2988.m") String>method(k);
    }
}
