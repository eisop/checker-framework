// Casts to floating-point types and masks of long values.  See CastedShifts.java and
// MaskedShifts.java for other casts and masks.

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
}
