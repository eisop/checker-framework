package org.junit.jupiter.api;

import org.opentest4j.MultipleFailuresError;

public class AssertionsBase {
    public static void assertNotNull(Object actual) throws MultipleFailuresError {}

    public static int size(Object o) throws MultipleFailuresError {
        return 0;
    }
}
