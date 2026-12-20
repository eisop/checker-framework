import org.checkerframework.framework.qual.Unused;
import org.checkerframework.framework.testchecker.util.Encrypted;

// Assigning a parenthesized null literal to an unused field is permitted, like the plain literal.
public class UnusedParenthesizedNull {

    @Unused(when = Encrypted.class)
    public Object f;

    void assignNull(@Encrypted UnusedParenthesizedNull this) {
        this.f = null;
        this.f = (null);
        this.f = ((null));
    }

    void assignOther(@Encrypted UnusedParenthesizedNull this, Object o) {
        // :: error: (unallowed.access)
        this.f = (o);
    }
}
