// This is not a test case. It is used by DesugaredClass.java.

public class Client {
    int m;
    DesugaredClass d;

    Client(int k) {
        m = k;
        d = new DesugaredClass(k);
    }
}
