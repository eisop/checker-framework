class Test {
    int consume(int p, int q) {
        return p;
    }

    void test1(boolean b, int x, boolean c) {
        while (b) {
            consume(x, c ? 1 : 2);
        }
    }

    void test2(boolean b, int x, boolean c) {
        while (b) {
            consume(x, c ? 1 : 2);
        }
    }
}
