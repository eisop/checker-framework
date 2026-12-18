package org.checkerframework.checker.nullness;

import com.sun.source.tree.Tree;

import org.checkerframework.common.basetype.BaseTypeChecker;
import org.checkerframework.common.basetype.BaseTypeVisitor;
import org.checkerframework.framework.type.AnnotatedTypeMirror;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedExecutableType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeParameterBounds;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.AnnotationUtils;

import java.util.ArrayList;
import java.util.List;

import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.type.TypeKind;

/** The visitor for the KeyFor Checker. */
public class KeyForVisitor extends BaseTypeVisitor<KeyForAnnotatedTypeFactory> {

    /**
     * Creates a new KeyForVisitor.
     *
     * @param checker the KeyFor Checker
     */
    public KeyForVisitor(BaseTypeChecker checker) {
        super(checker);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A lower bound that is {@code @UnknownKeyFor}, the default, is not compared with the type
     * argument; only the upper bound is checked. That default lets {@code null} be assigned to a
     * variable whose type is a type variable, but comparing it with the type argument would reject
     * every {@code @KeyFor} type argument and every captured wildcard of a JDK type, whose lower
     * bound is {@code @KeyForBottom}. The Nullness Checker prevents storing {@code null} where the
     * type argument is non-null. A use of a type variable that is written as {@code @UnknownKeyFor}
     * is the type argument for a client (see {@link
     * KeyForAnnotatedTypeFactory#createTypeVariableSubstitutor}), and a downcast to the type
     * variable is unsafe (see {@link #isTypeCastSafe}), so neither converts any value to the type
     * argument. A lower bound that is written as {@code @KeyFor}, as in {@code class C<@KeyFor("m")
     * T>}, is still checked.
     */
    @Override
    protected void checkTypeArguments(
            Tree toptree,
            List<? extends AnnotatedTypeParameterBounds> paramBounds,
            List<? extends AnnotatedTypeMirror> typeargs,
            List<? extends Tree> typeargTrees,
            CharSequence typeOrMethodName,
            List<?> paramNames) {
        List<AnnotatedTypeParameterBounds> checkedBounds = null;
        for (int i = 0; i < paramBounds.size(); i++) {
            AnnotatedTypeParameterBounds bounds = paramBounds.get(i);
            if (!isUnknownKeyFor(bounds.getLowerBound())) {
                continue;
            }
            if (checkedBounds == null) {
                checkedBounds = new ArrayList<>(paramBounds);
            }
            checkedBounds.set(
                    i,
                    new AnnotatedTypeParameterBounds(
                            bounds.getUpperBound(),
                            atypeFactory.getAnnotatedNullType(
                                    AnnotationMirrorSet.singleton(atypeFactory.KEYFORBOTTOM))));
        }
        super.checkTypeArguments(
                toptree,
                checkedBounds == null ? paramBounds : checkedBounds,
                typeargs,
                typeargTrees,
                typeOrMethodName,
                paramNames);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A downcast to a type variable whose lower bound is {@code @UnknownKeyFor} is unsafe: the
     * lower bound is not compared with the type argument, so the cast could convert any value to a
     * {@code @KeyFor} type argument.
     */
    @Override
    protected boolean isTypeCastSafe(AnnotatedTypeMirror castType, AnnotatedTypeMirror exprType) {
        if (castType.getKind() == TypeKind.TYPEVAR
                && exprType.getKind() != TypeKind.NULL
                && isUnknownKeyFor(((AnnotatedTypeVariable) castType).getLowerBound())
                && !types.isSubtype(exprType.getUnderlyingType(), castType.getUnderlyingType())) {
            return false;
        }
        return super.isTypeCastSafe(castType, exprType);
    }

    /**
     * Returns true if the KeyFor qualifier of {@code lowerBound} is {@code @UnknownKeyFor}, the
     * default for a lower bound.
     *
     * @param lowerBound the lower bound of a type parameter
     * @return true if the KeyFor qualifier of {@code lowerBound} is {@code @UnknownKeyFor}
     */
    private boolean isUnknownKeyFor(AnnotatedTypeMirror lowerBound) {
        AnnotationMirror anno =
                lowerBound.getEffectiveAnnotationInHierarchy(atypeFactory.UNKNOWNKEYFOR);
        return anno != null && AnnotationUtils.areSame(anno, atypeFactory.UNKNOWNKEYFOR);
    }

    @Override
    protected OverrideChecker createOverrideChecker(
            Tree overriderTree,
            AnnotatedExecutableType overriderMethodType,
            AnnotatedTypeMirror overriderType,
            AnnotatedTypeMirror overriderReturnType,
            AnnotatedExecutableType overriddenMethodType,
            AnnotatedDeclaredType overriddenType,
            AnnotatedTypeMirror overriddenReturnType) {
        return new KeyForOverrideChecker(
                overriderTree,
                overriderMethodType,
                overriderType,
                overriderReturnType,
                overriddenMethodType,
                overriddenType,
                overriddenReturnType);
    }

    /**
     * An override checker that does not compare a lower bound of a type parameter of the overriding
     * method that is {@code @UnknownKeyFor}, as {@link #checkTypeArguments} does not compare it
     * with a type argument. Without it, a method could not override a generic JDK method, whose
     * type parameters have a {@code @KeyForBottom} lower bound, without writing
     * {@code @KeyForBottom}.
     */
    protected class KeyForOverrideChecker extends OverrideChecker {
        /**
         * Creates a KeyForOverrideChecker.
         *
         * @param overriderTree the AST node of the overriding method or method reference
         * @param overriderMethodType the type of the overriding method
         * @param overriderType the type enclosing the overrider method, usually an
         *     AnnotatedDeclaredType; for Method References may be something else
         * @param overriderReturnType the return type of the overriding method
         * @param overriddenMethodType the type of the overridden method
         * @param overriddenType the declared type enclosing the overridden method
         * @param overriddenReturnType the return type of the overridden method
         */
        protected KeyForOverrideChecker(
                Tree overriderTree,
                AnnotatedExecutableType overriderMethodType,
                AnnotatedTypeMirror overriderType,
                AnnotatedTypeMirror overriderReturnType,
                AnnotatedExecutableType overriddenMethodType,
                AnnotatedDeclaredType overriddenType,
                AnnotatedTypeMirror overriddenReturnType) {
            super(
                    overriderTree,
                    overriderMethodType,
                    overriderType,
                    overriderReturnType,
                    overriddenMethodType,
                    overriddenType,
                    overriddenReturnType);
        }

        @Override
        protected boolean isTypeParameterBoundOverrideValid(
                AnnotatedTypeVariable overriddenTypeVar, AnnotatedTypeVariable overriderTypeVar) {
            if (isUnknownKeyFor(overriderTypeVar.getLowerBound())) {
                return typeHierarchy.isSubtype(
                        overriddenTypeVar.getUpperBound(), overriderTypeVar.getUpperBound());
            }
            return super.isTypeParameterBoundOverrideValid(overriddenTypeVar, overriderTypeVar);
        }
    }
}
