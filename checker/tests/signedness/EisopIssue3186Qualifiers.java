// The qualifiers of shifts for which the enclosing mask or cast makes the choice between >> and >>>
// irrelevant.  That the two shifts are equivalent does not imply that the result is nonnegative.

import org.checkerframework.checker.signedness.qual.Signed;
import org.checkerframework.checker.signedness.qual.SignedPositive;
import org.checkerframework.checker.signedness.qual.Unsigned;

public class EisopIssue3186Qualifiers {

    // A shift by a multiple of the width does not move any bits, so its value and its qualifier are
    // those of the left operand.

    static @SignedPositive int zeroOrPositive(int x) {
        // :: error: (return.type.incompatible)
        return (x >> 32) | 1;
    }

    static @Unsigned int zeroOrUnsigned(int x) {
        // :: error: (return.type.incompatible)
        return (x >> 32) | 1;
    }

    static @Signed int zeroOrSigned(@Unsigned int x) {
        // :: error: (return.type.incompatible)
        return (x >>> 32) | 1;
    }

    static @Unsigned int literalZero(int x) {
        // :: error: (return.type.incompatible)
        return (x >> 0) | 1;
    }

    static @Unsigned int intBy64(int x) {
        // :: error: (return.type.incompatible)
        return (x >>> 64) | 1;
    }

    static @SignedPositive long longBy64(long x) {
        // :: error: (return.type.incompatible)
        return (x >> 64) | 1L;
    }

    static @Signed long unsignedLongBy64(@Unsigned long x) {
        // :: error: (return.type.incompatible)
        return (x >> 64) | 1L;
    }

    static @SignedPositive int zeroLeftShift(int x) {
        // :: error: (return.type.incompatible)
        return (x << 32) | 1;
    }

    static @Signed int zeroKeepsSigned(int x) {
        // The choice of the shift operator does not matter.
        return (x >>> 32) | 1;
    }

    static @Unsigned int zeroKeepsUnsigned(@Unsigned int x) {
        return (x >> 32) | 1;
    }

    static @Unsigned long zeroKeepsUnsignedLong(@Unsigned long x) {
        return (x >> 64) | 1L;
    }

    // A mask that clears the sign bit makes the result nonnegative, for every shift.

    static @SignedPositive int zeroAnd(int x) {
        return (x >> 32) & 0xFF;
    }

    static @SignedPositive int zeroAndUnsigned(@Unsigned int x) {
        return (x >> 0) & 0xFF;
    }

    static @SignedPositive long zeroAndLong(long x) {
        return (x >>> 64) & 0xFFL;
    }

    static @SignedPositive int nonzeroAnd(int x) {
        return (x >>> 8) & 0x00FFFFFF;
    }

    static @SignedPositive long nonzeroAndMixedWidth(@Unsigned int x) {
        return (x >> 4) & 0x0FFFFFFFL;
    }

    static @SignedPositive int leftShiftAnd(int x) {
        return (x << 8) & 0xFFFF00;
    }

    static @SignedPositive int zeroAndKeepsSignBit(int x) {
        // :: error: (return.type.incompatible)
        return (x >> 32) & 0xFFFFFFFE;
    }

    // A mask that sets the sign bit makes the result negative, but it hides the bits that depend on
    // the signedness of x.

    static @SignedPositive int nonzeroOr(int x) {
        // :: error: (return.type.incompatible)
        return (x >> 8) | 0xFF000000;
    }

    static @Unsigned int nonzeroOrUnsigned(int x) {
        return (x >> 8) | 0xFF000000;
    }

    static @Signed int nonzeroOrSigned(@Unsigned int x) {
        return (x >> 8) | 0xFF000000;
    }

    // The most significant bit of the result of a narrowing cast can be any bit of x.

    static @SignedPositive byte castPositive(int x) {
        // :: error: (return.type.incompatible)
        return (byte) (x >> 8);
    }

    static @SignedPositive int castLongPositive(long x) {
        // :: error: (return.type.incompatible)
        return (int) (x >>> 32);
    }

    static @Unsigned byte castUnsigned(int x) {
        return (byte) (x >> 8);
    }

    static @Signed byte castSigned(@Unsigned int x) {
        return (byte) (x >> 8);
    }

    static @Unsigned byte zeroCast(int x) {
        // :: error: (return.type.incompatible)
        return (byte) (x >> 32);
    }

    static @Signed byte zeroCastSigned(int x) {
        return (byte) (x >>> 32);
    }

    // There is only one left shift, so a mask or cast does not change the qualifier.

    static @SignedPositive byte leftShiftCastPositive(int x) {
        // :: error: (return.type.incompatible)
        return (byte) (x << 3);
    }

    static @Unsigned byte leftShiftCastUnsigned(int x) {
        // :: error: (return.type.incompatible)
        return (byte) (x << 3);
    }

    static @Signed byte leftShiftCastSigned(int x) {
        return (byte) (x << 3);
    }

    static @Unsigned int leftShiftOr(int x) {
        // :: error: (return.type.incompatible)
        return (x << 8) | 0xFF000000;
    }

    static void assignments(int s, @Unsigned int u) {
        // :: error: (assignment.type.incompatible)
        @SignedPositive int p = (s >> 32) | 1;
        // :: error: (assignment.type.incompatible)
        @Unsigned int fromSigned = (s >> 0) | 1;
        // :: error: (assignment.type.incompatible)
        @Signed int fromUnsigned = (u >>> 64) | 1;
        @SignedPositive int masked = (u >> 32) & 0xFF;
    }

    // In a compound assignment, the shift has the type of the variable, which can be narrower than
    // int or boxed.
    static void compoundAssignments(byte b, short s, char c, Integer i, Long l, byte[] a) {
        b >>= 4;
        s >>= 0;
        c >>= 2;
        i >>= 2;
        l >>= 64;
        a[0] >>= 4;
        byte casted = (byte) (b >>= 4);
        int masked = (s >>= 4) | 0xF0000000;
    }

    static void unsignedCompoundAssignments(@Unsigned byte b, @Unsigned Integer i) {
        b >>>= 4;
        i >>>= 32;
        // :: error: (compound.assignment.shift.signed)
        b >>= 4;
    }
}
