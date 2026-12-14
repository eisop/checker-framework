package org.checkerframework.framework.type;

import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedNoType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedNullType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedPrimitiveType;

import java.util.IdentityHashMap;

/**
 * Copies the parts of a type that a primary annotation is propagated to, and shares the other parts
 * with the original. A declared, array, primitive, null, or no type is copied without its
 * components. A type variable, wildcard, or intersection type is copied together with these parts
 * of its bounds.
 *
 * <p>So replacing the primary annotations of the copy does not change the original, and the copy is
 * linear in the size of the original even if its type arguments are shared, as in a DAG.
 */
/*package-private*/ class QualifiedCopier extends AnnotatedTypeCopier {

    /** Creates a QualifiedCopier. */
    /*package-private*/ QualifiedCopier() {
        super(true);
    }

    @Override
    public AnnotatedTypeMirror visitDeclared(
            AnnotatedDeclaredType original,
            IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy) {
        AnnotatedDeclaredType copy = original.shallowCopy(true);
        if (original.isUnderlyingTypeRaw()) {
            copy.setIsUnderlyingTypeRaw();
        }
        return copy;
    }

    @Override
    public AnnotatedTypeMirror visitArray(
            AnnotatedArrayType original,
            IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy) {
        return original.shallowCopy(true);
    }

    @Override
    public AnnotatedTypeMirror visitPrimitive(
            AnnotatedPrimitiveType original,
            IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy) {
        return original.shallowCopy(true);
    }

    @Override
    public AnnotatedTypeMirror visitNull(
            AnnotatedNullType original,
            IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy) {
        return original.shallowCopy(true);
    }

    @Override
    public AnnotatedTypeMirror visitNoType(
            AnnotatedNoType original,
            IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy) {
        return original.shallowCopy(true);
    }
}
