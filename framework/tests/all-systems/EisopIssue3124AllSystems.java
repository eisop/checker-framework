// @below-java10-jdk-skip-test

// Tests an enhanced for loop over a multi-catch parameter whose alternatives are Iterable.

class EisopIssue3124AllSystems {
    abstract static class E1 extends RuntimeException implements Iterable<String> {}

    abstract static class E2 extends RuntimeException implements Iterable<String> {}

    void m() {
        try {
            m();
        } catch (E1 | E2 e) {
            for (String s : e) {}
            for (var s : e) {}
        }
    }

    @SuppressWarnings("rawtypes")
    abstract static class Raw1 extends RuntimeException implements Iterable {}

    @SuppressWarnings("rawtypes")
    abstract static class Raw2 extends RuntimeException implements Iterable {}

    void raw() {
        try {
            raw();
        } catch (Raw1 | Raw2 e) {
            for (Object o : e) {}
            for (var o : e) {}
        }
        try {
            raw();
        } catch (E1 | Raw1 e) {
            for (Object o : e) {}
        }
    }
}
