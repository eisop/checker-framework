// A string concatenation with null neither has obligations nor fulfills those of other operands.

import java.net.Socket;

class NullStringConcatenation {
    String leak() throws Exception {
        // :: error: (required.method.not.called)
        Socket s = new Socket("localhost", 1);
        return null + "a" + s + null;
    }

    String noLeak() throws Exception {
        Socket s = new Socket("localhost", 1);
        String result = "a" + null;
        s.close();
        return result;
    }
}
