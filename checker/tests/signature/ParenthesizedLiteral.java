import org.checkerframework.checker.signature.qual.BinaryName;
import org.checkerframework.checker.signature.qual.DotSeparatedIdentifiers;
import org.checkerframework.checker.signature.qual.InternalForm;

// A parenthesized literal argument is treated like the plain literal.
public class ParenthesizedLiteral {
    void chars(@BinaryName String bn, @InternalForm String iform) {
        @InternalForm String a = bn.replace('.', '/');
        @InternalForm String b = bn.replace(('.'), '/');
        @InternalForm String c = bn.replace('.', ('/'));
        @DotSeparatedIdentifiers String d = iform.replace(('/'), (('.')));
        // :: error: (assignment.type.incompatible)
        @InternalForm String e = bn.replace(('.'), (':'));
    }

    void strings(@BinaryName String bn, @InternalForm String iform) {
        @InternalForm String a = bn.replace(".", "/");
        @InternalForm String b = bn.replace(("."), "/");
        @InternalForm String c = bn.replace(".", ("/"));
        @DotSeparatedIdentifiers String d = iform.replace(("/"), ((".")));
        // :: error: (assignment.type.incompatible)
        @InternalForm String e = bn.replace(("."), (":"));
    }
}
