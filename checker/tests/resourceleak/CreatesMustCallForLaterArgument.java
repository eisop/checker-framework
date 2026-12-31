// `address` might assign the field `socket`, so a fact about the receiver of `connect` is not a
// fact
// about the field.  But the obligation that `connect` creates still is one of the field.

import org.checkerframework.checker.calledmethods.qual.EnsuresCalledMethods;
import org.checkerframework.checker.mustcall.qual.CreatesMustCallFor;
import org.checkerframework.checker.mustcall.qual.InheritableMustCall;
import org.checkerframework.checker.mustcall.qual.Owning;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketAddress;

@InheritableMustCall("close")
class CreatesMustCallForLaterArgument {
    private @Owning Socket socket = new Socket();

    SocketAddress address() {
        return new InetSocketAddress(1);
    }

    @CreatesMustCallFor("this")
    void connect() throws IOException {
        socket.connect(address());
    }

    @EnsuresCalledMethods(value = "this.socket", methods = "close")
    void close() throws IOException {
        socket.close();
    }
}
