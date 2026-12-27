// Casts to floating-point types, and masks of long type.  See CastedShifts.java and
// MaskedShifts.java for other casts and masks, and EisopIssue3186Qualifiers.java for the
// qualifiers of the results.

import org.checkerframework.checker.signedness.qual.Signed;
import org.checkerframework.checker.signedness.qual.Unsigned;

public class EisopIssue3186 {
    // A cast to a floating-point type may lose precision, but it preserves the difference in sign
    // between the results of the two right shifts.
    static double unsignedShift(@Unsigned long x) {
        return (double) (x >>> 32);
    }

    static double signedLongShift(long x) {
        return (double) (x >> 32);
    }

    static float signedIntShift(int i) {
        return (float) (i >> 3);
    }

    static double shiftByZero(long x) {
        return (double) (x >>> 0);
    }

    static float shiftByEffectiveZero(long x) {
        return (float) (x >>> 64);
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
    static @Unsigned long andHidesUpperBits(@Unsigned int i) {
        return (i >> 4) & 0x0FFFFFFFL;
    }

    static @Unsigned long orHidesUpperBits(@Unsigned int i) {
        return (i >> 4) | 0xFFFFFFFFF0000000L;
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
    static @Unsigned int largeShiftAmountAnd(@Unsigned int i) {
        return (i >> 36) & 0x0FFFFFFF;
    }

    static @Unsigned int largeShiftAmountOr(@Unsigned int i) {
        return (i >> 36) | 0xF0000000;
    }

    static @Unsigned int effectiveZeroShiftAmount(@Unsigned int i) {
        return (i >> 32) & 0xFF;
    }

    static @Unsigned int largeShiftAmountOtherMask(@Unsigned int i) {
        // :: error: (shift.signed)
        return (i >> 36) & 0x1FFFFFFF;
    }

    // A long is shifted by the shift amount modulo 64.
    static @Unsigned long largeLongShiftAmount(@Unsigned long x) {
        return (x >> 68) & 0xFFL;
    }

    // The largest shift distances: only the least significant bit is the same for both shifts.
    static @Unsigned long maxLongDistance(@Unsigned long x) {
        return (x >> 63) | 0xFFFFFFFFFFFFFFFEL;
    }

    static @Unsigned long maxLongDistanceOtherMask(@Unsigned long x) {
        // :: error: (shift.signed)
        return (x >> 63) | 0xFFFFFFFFFFFFFFFCL;
    }

    static @Unsigned long maxIntDistance(@Unsigned int i) {
        return (i >> 31) | 0xFFFFFFFFFFFFFFFEL;
    }

    static char signedToChar(@Signed int i) {
        // :: error: (shift.unsigned)
        return (char) (i >>> 17);
    }
}
