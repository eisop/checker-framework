import org.checkerframework.checker.signedness.qual.Unsigned;

// A parenthesized literal shift amount is treated like the plain literal.
public class ParenthesizedLiteral {
    void maskedShifts(@Unsigned int u) {
        int a = (u >> 8) & 0xFF;
        int b = (u >> (8)) & 0xFF;
        int c = (u >> ((8))) & (0xFF);
        // :: error: (shift.signed)
        int d = (u >> (8)) & 0xFFFFFFFF;
    }

    void castedShifts(@Unsigned int u) {
        byte a = (byte) (u >> 24);
        byte b = (byte) (u >> (24));
        // :: error: (shift.signed)
        byte c = (byte) (u >> (25));
    }

    // A char literal is not handled as a shift amount or mask, so these shifts are reported.
    void charLiterals(@Unsigned int u) {
        // :: error: (shift.signed)
        byte a = (byte) (u >> ('a'));
        // :: error: (shift.signed)
        int b = (u >> 'a') & 0xFF;
        // :: error: (shift.signed)
        int c = (u >> 8) & 'a';
    }
}
