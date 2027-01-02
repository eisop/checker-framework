package org.junit.jupiter.api;

import org.junit.jupiter.api.function.Executable;
import org.opentest4j.MultipleFailuresError;

public class Assertions {
    public static void assertAll(Executable... executables) throws MultipleFailuresError {}

    public static void assertNotNull(Object actual) {}
}
