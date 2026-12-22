package org.checkerframework.dataflow.expression;

import com.sun.tools.javac.main.JavaCompiler;
import com.sun.tools.javac.main.Option;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;
import com.sun.tools.javac.util.Context;
import com.sun.tools.javac.util.Options;

import org.checkerframework.javacutil.ElementUtils;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;

/**
 * Tests that {@link ThisReference}, {@link SuperReference}, {@link FieldAccess}, and {@link
 * MethodCall} treat {@code this} and {@code super} as the same object only within one class, that
 * {@code equals} is an equivalence relation consistent with {@code hashCode}, and that {@code
 * syntacticEquals} agrees with {@code equals} for these expressions.
 */
public class ReceiverEqualityTest {

    /** {@code java.util.ArrayList}, a class that is not final. */
    private TypeElement arrayList;

    /** {@code java.util.LinkedList}, another class that is not final. */
    private TypeElement linkedList;

    /** {@code java.lang.Boolean}, a final class that does not override {@code Object.clone()}. */
    private TypeElement booleanClass;

    /** {@code java.lang.String}, a final class that overrides {@code Object.hashCode()}. */
    private TypeElement stringClass;

    /** The field {@code java.util.AbstractList.modCount}, inherited by both lists. */
    private VariableElement modCount;

    /** {@code Object.hashCode()}, which is not final. */
    private ExecutableElement hashCodeMethod;

    /** {@code Object.getClass()}, which is final. */
    private ExecutableElement getClassMethod;

    /** {@code Object.clone()}, which is not final. */
    private ExecutableElement cloneMethod;

    /** Builds a minimal {@link ProcessingEnvironment}, as {@code BinaryOperationTest} does. */
    @Before
    public void setUp() {
        Context context = new Context();
        Options options = Options.instance(context);
        options.put(Option.SOURCE, "8");
        options.put(Option.TARGET, "8");
        ProcessingEnvironment env = JavacProcessingEnvironment.instance(context);
        JavaCompiler javac = JavaCompiler.instance(context);
        javac.initModules(com.sun.tools.javac.util.List.nil());
        javac.enterDone();

        Elements elements = env.getElementUtils();
        arrayList = elements.getTypeElement("java.util.ArrayList");
        linkedList = elements.getTypeElement("java.util.LinkedList");
        booleanClass = elements.getTypeElement("java.lang.Boolean");
        stringClass = elements.getTypeElement("java.lang.String");
        TypeElement object = elements.getTypeElement("java.lang.Object");
        modCount =
                ElementUtils.findFieldInType(
                        elements.getTypeElement("java.util.AbstractList"), "modCount");
        hashCodeMethod = method(object, "hashCode");
        getClassMethod = method(object, "getClass");
        cloneMethod = method(object, "clone");
    }

    /**
     * Returns the method of {@code type} named {@code name} that has no parameters.
     *
     * @param type a class
     * @param name the name of a method of it without parameters
     * @return the method
     */
    private static ExecutableElement method(TypeElement type, String name) {
        for (ExecutableElement m : ElementFilter.methodsIn(type.getEnclosedElements())) {
            if (m.getSimpleName().contentEquals(name) && m.getParameters().isEmpty()) {
                return m;
            }
        }
        throw new AssertionError("no method " + name + " in " + type);
    }

    /**
     * Returns the {@code this} of {@code type}.
     *
     * @param type a class
     * @return the {@code this} of {@code type}
     */
    private static ThisReference thisOf(TypeElement type) {
        return new ThisReference(type.asType());
    }

    /**
     * Returns a {@code super} used in {@code type}.
     *
     * @param type a class
     * @return a {@code super} used in {@code type}
     */
    private static SuperReference superOf(TypeElement type) {
        return new SuperReference(type.getSuperclass(), type);
    }

    /**
     * Returns a call of {@code method} without arguments on {@code receiver}.
     *
     * @param receiver the receiver
     * @param method a method without parameters
     * @return the call
     */
    private static MethodCall call(JavaExpression receiver, ExecutableElement method) {
        return new MethodCall(method.getReturnType(), method, receiver, Collections.emptyList());
    }

    /**
     * Checks that {@code equals} is reflexive, symmetric, and transitive on {@code exprs}, that
     * equal expressions have equal hash codes, and that {@code syntacticEquals} agrees with {@code
     * equals}.
     *
     * @param exprs the expressions to compare pairwise
     */
    private static void assertEquivalence(List<? extends JavaExpression> exprs) {
        for (JavaExpression a : exprs) {
            Assert.assertTrue("reflexivity of " + a, a.equals(a));
            for (JavaExpression b : exprs) {
                boolean ab = a.equals(b);
                Assert.assertEquals("symmetry of " + a + " and " + b, ab, b.equals(a));
                Assert.assertEquals(
                        "syntacticEquals of " + a + " and " + b, ab, a.syntacticEquals(b));
                if (ab) {
                    Assert.assertEquals("hashCode of " + a, a.hashCode(), b.hashCode());
                    for (JavaExpression c : exprs) {
                        if (b.equals(c)) {
                            Assert.assertTrue(
                                    "transitivity of " + a + ", " + b + ", " + c, a.equals(c));
                        }
                    }
                }
            }
        }
    }

    /** {@code this} and {@code super} are equal only to themselves of the same class. */
    @Test
    public void thisAndSuperReferences() {
        ThisReference thisA = thisOf(arrayList);
        SuperReference superA = superOf(arrayList);
        Assert.assertEquals(thisA, thisOf(arrayList));
        Assert.assertEquals(superA, superOf(arrayList));
        Assert.assertNotEquals(thisA, thisOf(linkedList));
        Assert.assertNotEquals(superA, superOf(linkedList));
        Assert.assertFalse(thisA.equals(superA));
        assertEquivalence(
                Arrays.asList(
                        thisA,
                        thisOf(arrayList),
                        superA,
                        superOf(arrayList),
                        thisOf(linkedList),
                        superOf(linkedList)));
    }

    /** {@code this.f} and {@code super.f} are the same field only in the same class. */
    @Test
    public void fieldAccesses() {
        FieldAccess thisA = new FieldAccess(thisOf(arrayList), modCount);
        FieldAccess superA = new FieldAccess(superOf(arrayList), modCount);
        FieldAccess thisB = new FieldAccess(thisOf(linkedList), modCount);
        FieldAccess superB = new FieldAccess(superOf(linkedList), modCount);
        Assert.assertEquals(thisA, superA);
        Assert.assertEquals(thisB, superB);
        Assert.assertNotEquals(superA, superB);
        Assert.assertNotEquals(thisA, superB);
        assertEquivalence(Arrays.asList(thisA, superA, thisB, superB));
    }

    /**
     * {@code this.m()} and {@code super.m()} are the same call only in the same class and only if
     * {@code m} cannot be overridden there.
     */
    @Test
    public void methodCalls() {
        MethodCall thisHash = call(thisOf(arrayList), hashCodeMethod);
        MethodCall superHash = call(superOf(arrayList), hashCodeMethod);
        MethodCall thisGetClass = call(thisOf(arrayList), getClassMethod);
        MethodCall superGetClass = call(superOf(arrayList), getClassMethod);
        MethodCall otherSuperGetClass = call(superOf(linkedList), getClassMethod);
        MethodCall thisCloneFinalClass = call(thisOf(booleanClass), cloneMethod);
        MethodCall superCloneFinalClass = call(superOf(booleanClass), cloneMethod);
        // As a viewpoint-adapted call, this.hashCode() keeps Object.hashCode(), which String
        // overrides.
        MethodCall thisHashOverridingFinalClass = call(thisOf(stringClass), hashCodeMethod);
        MethodCall superHashOverridingFinalClass = call(superOf(stringClass), hashCodeMethod);
        // An overridable method in a class that is not final.
        Assert.assertNotEquals(thisHash, superHash);
        // A final method.
        Assert.assertEquals(thisGetClass, superGetClass);
        Assert.assertNotEquals(thisGetClass, otherSuperGetClass);
        // A final class that does not override the method.
        Assert.assertEquals(thisCloneFinalClass, superCloneFinalClass);
        // A final class that overrides the method.
        Assert.assertNotEquals(thisHashOverridingFinalClass, superHashOverridingFinalClass);
        assertEquivalence(
                Arrays.asList(
                        thisHash,
                        superHash,
                        thisGetClass,
                        superGetClass,
                        otherSuperGetClass,
                        call(thisOf(linkedList), getClassMethod),
                        thisCloneFinalClass,
                        superCloneFinalClass,
                        thisHashOverridingFinalClass,
                        superHashOverridingFinalClass));
    }
}
