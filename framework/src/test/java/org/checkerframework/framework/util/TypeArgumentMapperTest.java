package org.checkerframework.framework.util;

import com.sun.source.util.JavacTask;

import org.checkerframework.javacutil.Pair;
import org.junit.Assert;
import org.junit.Test;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;

/** Tests for {@link TypeArgumentMapper}. */
public class TypeArgumentMapperTest {

    /** The classes whose type parameters are mapped. */
    private static final String CODE =
            "class A<A1, A2> {}\n"
                    + "class Same<S1, S2> extends A<S1, S2> {}\n"
                    + "class Swapped<W1, W2> extends Same<W2, W1> {}\n"
                    + "class SwappedTwice<T1, T2> extends Swapped<T2, T1> {}\n"
                    + "class Repeated<R1> extends Same<R1, R1> {}\n"
                    + "class RepeatedSub<Q1, Q2> extends Repeated<Q2> {}\n"
                    + "class Concrete<C1> extends Same<String, C1> {}\n"
                    + "class ConcreteSub<D1> extends Concrete<D1> {}\n";

    /**
     * Returns the mapping from the type parameters of a class in {@link #CODE} to those of {@code
     * A}.
     *
     * @param subtype the name of a class
     * @return for each pair, the index in {@code subtype}, "->", and the index in {@code A}
     * @throws IOException if compilation fails
     */
    private static Set<String> mapToA(String subtype) throws IOException {
        JavaFileObject source =
                new SimpleJavaFileObject(
                        URI.create("string:///A.java"), JavaFileObject.Kind.SOURCE) {
                    @Override
                    public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                        return CODE;
                    }
                };
        JavacTask task =
                (JavacTask)
                        ToolProvider.getSystemJavaCompiler()
                                .getTask(
                                        null,
                                        null,
                                        null,
                                        Collections.singletonList("-proc:none"),
                                        null,
                                        Collections.singletonList(source));
        task.analyze();
        Set<String> result = new HashSet<>();
        for (Pair<Integer, Integer> pair :
                TypeArgumentMapper.mapTypeArgumentIndices(
                        task.getElements().getTypeElement(subtype),
                        task.getElements().getTypeElement("A"),
                        task.getTypes())) {
            result.add(pair.first + "->" + pair.second);
        }
        return result;
    }

    /**
     * Asserts that {@link #mapToA} returns the given pairs.
     *
     * @param subtype the name of a class
     * @param expected the expected pairs, as "0->1"
     * @throws IOException if compilation fails
     */
    private static void assertMapping(String subtype, String... expected) throws IOException {
        Assert.assertEquals(new HashSet<>(Arrays.asList(expected)), mapToA(subtype));
    }

    /**
     * Tests a class and its direct subclass.
     *
     * @throws IOException if compilation fails
     */
    @Test
    public void testDirect() throws IOException {
        assertMapping("A", "0->0", "1->1");
        assertMapping("Same", "0->0", "1->1");
    }

    /**
     * Tests classes that are more than one step from the supertype.
     *
     * @throws IOException if compilation fails
     */
    @Test
    public void testDistant() throws IOException {
        assertMapping("Swapped", "1->0", "0->1");
        assertMapping("SwappedTwice", "0->0", "1->1");
        assertMapping("Repeated", "0->0", "0->1");
        assertMapping("RepeatedSub", "1->0", "1->1");
        assertMapping("Concrete", "0->1");
        assertMapping("ConcreteSub", "0->1");
    }
}
