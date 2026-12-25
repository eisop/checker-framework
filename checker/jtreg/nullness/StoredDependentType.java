/*
 * @test
 * @summary A dependent type annotation on a field is stored once, as it is written.
 *
 * defaultsPersist/Fields.java checks that it is stored once, but not its expression.
 *
 * @compile -processor org.checkerframework.checker.nullness.NullnessChecker StoredDependentType.java
 * @run main StoredDependentType
 */

import org.checkerframework.checker.nullness.qual.KeyFor;
import org.checkerframework.checker.nullness.qual.Nullable;

import java.lang.annotation.Annotation;
import java.util.Arrays;

public class StoredDependentType {
    Object map = new Object();

    // The standardized form of the expression is `this.map`.
    @KeyFor("map") @Nullable Object field;

    public static void main(String[] args) throws NoSuchFieldException {
        int count = 0;
        // This throws an AnnotationFormatError if an annotation is stored twice.
        for (Annotation anno :
                StoredDependentType.class
                        .getDeclaredField("field")
                        .getAnnotatedType()
                        .getAnnotations()) {
            if (anno instanceof KeyFor) {
                count++;
                String[] value = ((KeyFor) anno).value();
                if (!Arrays.equals(value, new String[] {"map"})) {
                    throw new Error("Unexpected expressions: " + Arrays.toString(value));
                }
            }
        }
        if (count != 1) {
            throw new Error("Expected one @KeyFor annotation, found " + count);
        }
    }
}
