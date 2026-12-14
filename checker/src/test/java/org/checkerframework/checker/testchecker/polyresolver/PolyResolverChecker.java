package org.checkerframework.checker.testchecker.polyresolver;

import org.checkerframework.checker.tainting.TaintingChecker;

/**
 * A Tainting Checker whose qualifier polymorphism overrides only {@code
 * QualifierPolymorphism#resolve(AnnotatedExecutableType, AnnotatedExecutableType)}, to test that
 * such an override still runs for member references.
 */
public class PolyResolverChecker extends TaintingChecker {
    /** Creates a PolyResolverChecker. */
    public PolyResolverChecker() {}
}
