// If the right operand of a comparison changes the value of the left operand, then the comparison
// is
// not about the new value.

class LaterOperand {
    void comparison(int[] a, int j) {
        int i = 0;
        if (i < (j = a.length)) {
            a[i] = 0;
        }
        if (i < (i = a.length)) {
            // :: error: (array.access.unsafe.high)
            a[i] = 0;
        }
    }
}
