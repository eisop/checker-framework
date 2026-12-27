// Casts to floating-point types, and masks of long type.  See CastedShifts.java and
// MaskedShifts.java for other casts and masks.

import org.checkerframework.checker.signedness.qual.Signed;
import org.checkerframework.checker.signedness.qual.Unsigned;

public class EisopIssue3186 {
    // A cast to a floating-point type does not discard any bits.
    static double unsignedShift(@Unsigned long x) {
        return (double) (x >>> 32);
    }

    static double signedShift(long x, int i) {
        return (double) (x >> 32) + (float) (i >> 3);
    }

    static double shiftByZero(long x) {
        return (double) (x >>> 0);
    }

    static double unsignedShiftOfSigned(long x) {
        // :: error: (shift.unsigned)
        return (double) (x >>> 32);
    }

    static float signedShiftOfUnsigned(@Unsigned int i) {
        // :: error: (shift.signed)
        return (float) (i >> 3);
    }

    static @Unsigned long maskAllIntroducedBits(@Unsigned long x) {
        return (x >> 32) | 0xFFFFFFFF00000000L;
    }

    static @Unsigned long maskOtherBits(@Unsigned long x) {
        // :: error: (shift.signed)
        return (x >> 32) | 0x00000000FFFFFFFFL;
    }

    static @Unsigned long maskNoBits(@Unsigned long x) {
        // :: error: (shift.signed)
        return (x >> 32) | 0L;
    }

    // The result of an int shift is converted to long before a long mask is applied, so the mask
    // must also hide the upper 32 bits.
    static @Unsigned long longMaskOfIntShift(@Unsigned int i) {
        return ((i >> 4) & 0x0FFFFFFFL) + ((i >> 4) | 0xFFFFFFFFF0000000L);
    }

    static @Unsigned long andKeepsUpperBits(@Unsigned int i) {
        // :: error: (shift.signed)
        return (i >> 4) & 0xFFFFFFFF0FFFFFFFL;
    }

    static @Unsigned long orKeepsUpperBits(@Unsigned int i) {
        // :: error: (shift.signed)
        return (i >> 4) | 0xF0000000L;
    }

    static @Signed long signedOrKeepsUpperBits(@Signed int i) {
        // :: error: (shift.unsigned)
        return (i >>> 4) | 0xF0000000L;
    }

    // An int is shifted by the shift amount modulo 32.
    static @Unsigned int largeShiftAmount(@Unsigned int i) {
        return ((i >> 36) & 0x0FFFFFFF) + ((i >> 36) | 0xF0000000) + ((i >> 32) & 0xFF);
    }

    static @Unsigned int largeShiftAmountOtherMask(@Unsigned int i) {
        // :: error: (shift.signed)
        return (i >> 36) & 0x1FFFFFFF;
    }

    static char signedToChar(@Signed int i) {
        // :: error: (shift.unsigned)
        return (char) (i >>> 17);
    }
}
