// Tests an enhanced for loop over a multi-catch parameter whose alternatives are Iterable.

class EisopIssue3124AllSystems {
    abstract static class E1 extends RuntimeException implements Iterable<String> {}

    abstract static class E2 extends RuntimeException implements Iterable<String> {}

    void m() {
        try {
            m();
        } catch (E1 | E2 e) {
            for (String s : e) {}
        }
    }
}
