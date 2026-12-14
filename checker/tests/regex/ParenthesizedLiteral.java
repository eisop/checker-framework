import java.util.regex.Matcher;
import java.util.regex.Pattern;

// A parenthesized literal argument is treated like the plain literal.
public class ParenthesizedLiteral {
    void groupCount(String s) {
        Pattern p = Pattern.compile("(a)(b)");
        Matcher m = p.matcher(s);
        m.group(2);
        m.group((2));
        m.start(((2)));
        m.end((2));
        // :: error: (group.count.invalid)
        m.group(3);
        // :: error: (group.count.invalid)
        m.group((3));
        // :: error: (group.count.invalid)
        m.start((3));
        // :: error: (group.count.invalid)
        m.end(((3)));
    }

    void literalFlag(String s) {
        Pattern.compile(s, Pattern.LITERAL);
        Pattern.compile(s, (Pattern.LITERAL));
        // :: error: (argument.type.incompatible)
        Pattern.compile(s, (Pattern.CASE_INSENSITIVE));
    }
}
