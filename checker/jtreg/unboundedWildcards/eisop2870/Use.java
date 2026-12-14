/*
 * @test
 * @summary The lub of a wildcard read from bytecode, which does not record the bound of its type
 * parameter, and a wildcard from source.
 *
 * @compile Lib.java
 * @compile -processor org.checkerframework.checker.tainting.TaintingChecker Use.java
 */

import java.util.Collections;
import java.util.List;

public class Use {
    List<Bounded<?>> lub(Lib lib, boolean c) {
        return c ? Collections.<Bounded<?>>emptyList() : lib.get();
    }
}
