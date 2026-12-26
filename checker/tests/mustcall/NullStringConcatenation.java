// Tests string concatenations whose operand has the null type.

import java.net.Socket;

class NullStringConcatenation {
    String field = "a" + null;

    String concatenate(String s, boolean b, Socket socket) {
        String t = s + null;
        t = null + s;
        t = "" + null + null;
        t = s + (null);
        t = s + (b ? null : null);
        t = s + (String) null;
        t += null;
        // A conversion of an object with obligations is still a String without obligations.
        t = null + s + socket;
        return t;
    }
}
