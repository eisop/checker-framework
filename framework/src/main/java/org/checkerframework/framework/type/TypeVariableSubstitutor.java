package org.checkerframework.framework.type;

import org.checkerframework.checker.nullness.qual.MonotonicNonNull;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedNoType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedNullType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedPrimitiveType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.TypesUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.Element;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;

/** TypeVariableSubstitutor replaces type variables from a declaration with arguments to its use. */
public class TypeVariableSubstitutor {

    /** Create a TypeVariableSubstitutor. */
    public TypeVariableSubstitutor() {}

    /**
     * Given a mapping from type variable to its type argument, replace each instance of a type
     * variable with a copy of type argument.
     *
     * <p>This method is {@code final}: it is a convenience entry point, not an extension point. A
     * checker that wants to customize substitution should override {@link
     * #substituteTypeVariable(AnnotatedTypeMirror, AnnotatedTypeVariable, boolean)} instead
     * (installed via {@code AnnotatedTypeFactory#createTypeVariableSubstitutor}), so there is
     * exactly one override point rather than two arities that could be overridden inconsistently.
     *
     * @see #substituteTypeVariable(AnnotatedTypeMirror,
     *     org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable, boolean)
     * @param typeVarToTypeArgument a mapping from type variable to its type argument
     * @param type the type to substitute
     * @return a copy of type with its type variables substituted
     */
    public final AnnotatedTypeMirror substitute(
            Map<TypeVariable, AnnotatedTypeMirror> typeVarToTypeArgument,
            AnnotatedTypeMirror type) {
        return substitute(typeVarToTypeArgument, type, false);
    }

    /**
     * Given a mapping from type variable to its type argument, replace each instance of a type
     * variable with a copy of type argument.
     *
     * <p>This method is {@code final}; see {@link #substitute(Map, AnnotatedTypeMirror)}.
     *
     * @see #substituteTypeVariable(AnnotatedTypeMirror,
     *     org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable, boolean)
     * @param typeVarToTypeArgument a mapping from type variable to its type argument
     * @param type the type to substitute
     * @param typeArgumentsInferred whether the type arguments in {@code typeVarToTypeArgument} were
     *     inferred by the type checker, as opposed to written explicitly by the programmer at the
     *     call site
     * @return a copy of type with its type variables substituted
     */
    public final AnnotatedTypeMirror substitute(
            Map<TypeVariable, AnnotatedTypeMirror> typeVarToTypeArgument,
            AnnotatedTypeMirror type,
            boolean typeArgumentsInferred) {
        return new Visitor(typeVarToTypeArgument, true, typeArgumentsInferred).visit(type);
    }

    /**
     * Given a mapping from type variable to its type argument, replace each instance of a type
     * variable with the given type argument itself, not a copy.
     *
     * <p>A use with a primary annotation, as {@code @Nullable T}, is replaced with a qualified copy
     * of the type argument that has the annotation of the use. Only the parts of the type argument
     * that a primary annotation is propagated to are copied: a type variable or wildcard and,
     * transitively, the bounds of those, and the alternatives of a union or intersection. The
     * components of a declared or array type, such as type arguments, are shared with the type
     * argument, as the type argument itself is shared by an unannotated use. So the type argument
     * is not changed, uses with different annotations get distinct copies, and uses with the same
     * annotations share one copy.
     *
     * @see #substituteTypeVariable(AnnotatedTypeMirror,
     *     org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable, boolean)
     * @param typeVarToTypeArgument a mapping from type variable to its type argument
     * @param type the type to substitute
     * @return a copy of type with its type variables substituted
     */
    public AnnotatedTypeMirror substituteWithoutCopyingTypeArguments(
            Map<TypeVariable, AnnotatedTypeMirror> typeVarToTypeArgument,
            AnnotatedTypeMirror type) {
        Visitor visitor = new Visitor(typeVarToTypeArgument, false, false);
        AnnotatedTypeMirror result = visitor.visit(type);
        visitor.completeQualifiedUses();
        return result;
    }

    /**
     * Replaces, in place, the bounds of each of {@code types} that is a type variable or wildcard
     * with those bounds with the type variables substituted as by {@link
     * #substituteWithoutCopyingTypeArguments}. Other types in {@code types} are not changed.
     *
     * <p>Use this method, rather than {@link #substituteWithoutCopyingTypeArguments} for each
     * bound, when the type arguments in {@code typeVarToTypeArgument} are among {@code types}, as
     * for the type variables of a declaration or fresh type variables in inference: the qualified
     * copy of such a type argument for an annotated use gets the bounds of the type argument only
     * after all of the bounds are substituted and set, so it does not depend on the order of {@code
     * types}.
     *
     * @param typeVarToTypeArgument a mapping from type variable to its type argument
     * @param types the types whose bounds to substitute
     */
    public void substituteInBoundsWithoutCopyingTypeArguments(
            Map<TypeVariable, AnnotatedTypeMirror> typeVarToTypeArgument,
            List<? extends AnnotatedTypeMirror> types) {
        Visitor visitor = new Visitor(typeVarToTypeArgument, false, false);
        for (AnnotatedTypeMirror type : types) {
            if (type.getKind() == TypeKind.TYPEVAR) {
                AnnotatedTypeVariable typeVar = (AnnotatedTypeVariable) type;
                AnnotatedTypeMirror upperBound = visitor.visit(typeVar.getUpperBound());
                AnnotatedTypeMirror lowerBound = visitor.visit(typeVar.getLowerBound());
                typeVar.setUpperBound(upperBound);
                typeVar.setLowerBound(lowerBound);
            } else if (type.getKind() == TypeKind.WILDCARD) {
                AnnotatedWildcardType wildcard = (AnnotatedWildcardType) type;
                AnnotatedTypeMirror extendsBound = visitor.visit(wildcard.getExtendsBound());
                AnnotatedTypeMirror superBound = visitor.visit(wildcard.getSuperBound());
                wildcard.setExtendsBound(extendsBound);
                wildcard.setSuperBound(superBound);
            }
        }
        visitor.completeQualifiedUses();
    }

    /**
     * Given the types of a type parameter declaration, the argument to that type parameter
     * declaration, and a given use of that declaration, return a substitute for the use with the
     * correct annotations.
     *
     * <p>To determine what primary annotations are correct for the substitute the following rules
     * are used: If the type variable use has a primary annotation then apply that primary
     * annotation to the substitute. Otherwise, use the annotations of the argument.
     *
     * @param argument the argument to declaration (this will be a value in typeParamToArg)
     * @param use the use that is being replaced
     * @param argumentIsInferred whether {@code argument} is a type argument that the type checker
     *     inferred (true), as opposed to one the programmer wrote explicitly at the call site
     *     (false)
     * @return a deep copy of argument with the appropriate annotations applied
     */
    protected AnnotatedTypeMirror substituteTypeVariable(
            AnnotatedTypeMirror argument, AnnotatedTypeVariable use, boolean argumentIsInferred) {
        AnnotatedTypeMirror substitute = argument.deepCopy(true);
        if (!use.getAnnotationsField().isEmpty()) {
            substitute.replaceAnnotations(use.getAnnotationsField());
        }
        return substitute;
    }

    /**
     * Visitor that makes the substitution. This is an inner class so that its methods cannot be
     * called by clients of {@link TypeVariableSubstitutor}.
     */
    protected class Visitor extends AnnotatedTypeCopier {

        /**
         * A mapping from {@link TypeParameterElement} to the {@link AnnotatedTypeMirror} that
         * should replace its uses.
         */
        private final Map<TypeParameterElement, AnnotatedTypeMirror> elementToArgMap;

        /**
         * A list of type variables that should be replaced by the type mirror at the same index in
         * {@code typeMirrors}
         */
        private final List<TypeVariable> typeVars;

        /**
         * A list of TypeMirrors that should replace the type variable at the same index in {@code
         * typeVars}
         */
        private final List<TypeMirror> typeMirrors;

        /**
         * True if a copy of type argument should be substituted. If false, the type argument itself
         * is substituted, or for a use with a primary annotation a qualified copy of it (see {@link
         * #substituteWithoutCopyingTypeArguments}).
         */
        private final boolean copyArgument;

        /**
         * The qualified copies of type arguments made by this visitor, by type argument and then by
         * the annotations of the use. Created on first use: only a visitor that does not copy type
         * arguments makes qualified copies.
         */
        private @MonotonicNonNull IdentityHashMap<
                        AnnotatedTypeMirror, Map<AnnotationMirrorSet, AnnotatedTypeMirror>>
                qualifiedUses = null;

        /**
         * The qualified copies of type variables and wildcards whose bounds are not set yet, mapped
         * to the type argument they are a copy of. Their bounds are copied from the type argument
         * only in {@link #completeQualifiedUses}, because the bounds of the type argument may be
         * set after it is substituted (see {@link #substituteInBoundsWithoutCopyingTypeArguments}).
         * Created on first use.
         */
        private @MonotonicNonNull IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror>
                incomplete = null;

        /**
         * Whether the type arguments in {@code elementToArgMap} were inferred by the type checker,
         * as opposed to written explicitly by the programmer at the call site.
         */
        private final boolean typeArgumentsInferred;

        /**
         * Creates the Visitor.
         *
         * @param typeParamToArg mapping from TypeVariable to the AnnotatedTypeMirror that will
         *     replace it
         * @param copyArgument whether or not a copy of type argument should be substituted
         * @param typeArgumentsInferred whether the type arguments in {@code typeParamToArg} were
         *     inferred by the type checker, as opposed to written explicitly by the programmer at
         *     the call site
         */
        public Visitor(
                Map<TypeVariable, AnnotatedTypeMirror> typeParamToArg,
                boolean copyArgument,
                boolean typeArgumentsInferred) {
            int size = typeParamToArg.size();
            elementToArgMap = new HashMap<>(size);
            typeVars = new ArrayList<>(size);
            typeMirrors = new ArrayList<>(size);

            for (Map.Entry<TypeVariable, AnnotatedTypeMirror> paramToArg :
                    typeParamToArg.entrySet()) {
                elementToArgMap.put(
                        (TypeParameterElement) paramToArg.getKey().asElement(),
                        paramToArg.getValue());
                typeVars.add(paramToArg.getKey());
                typeMirrors.add(paramToArg.getValue().getUnderlyingType());
            }
            this.copyArgument = copyArgument;
            this.typeArgumentsInferred = typeArgumentsInferred;
        }

        @SuppressWarnings({
            // The cast type has the qualifiers of the operand, which T need not accept.
            "interning:return.type.incompatible",
            "rlccalledmethods:return.type.incompatible",
            "signature:return.type.incompatible"
        })
        @Override
        protected <T extends AnnotatedTypeMirror> T makeCopy(T original) {
            if (original.getKind() == TypeKind.TYPEVAR) {
                return super.makeCopy(original);
            }
            TypeMirror s =
                    TypesUtils.substitute(
                            original.getUnderlyingType(),
                            typeVars,
                            typeMirrors,
                            original.atypeFactory.processingEnv);

            @SuppressWarnings("unchecked")
            T copy =
                    (T)
                            AnnotatedTypeMirror.createType(
                                    s, original.atypeFactory, original.isDeclaration());
            maybeCopyPrimaryAnnotations(original, copy);

            return copy;
        }

        @Override
        public AnnotatedTypeMirror visitTypeVariable(
                AnnotatedTypeVariable original,
                IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy) {
            if (visitingExecutableTypeParam) {
                // AnnotatedExecutableType differs from AnnotatedDeclaredType in that its list of
                // type parameters cannot be adapted in place since the
                // AnnotatedExecutable.typeVarTypes field is of type AnnotatedTypeVariable and not
                // AnnotatedTypeMirror.  When substituting, all component types that contain a use
                // of the executable's type parameters will be substituted.  The executable's type
                // parameters will have their bounds substituted but the top-level
                // AnnotatedTypeVariable's will remain
                visitingExecutableTypeParam = false;
                return super.visitTypeVariable(original, originalToCopy);
            } else {
                Element typeVarElem = original.getUnderlyingType().asElement();
                AnnotatedTypeMirror argument = elementToArgMap.get(typeVarElem);
                if (argument != null) {
                    if (copyArgument) {
                        return substituteTypeVariable(argument, original, typeArgumentsInferred);
                    } else if (!original.getAnnotationsField().isEmpty()) {
                        // A use with a primary annotation, as @Nullable E in F extends @Nullable E,
                        // keeps that annotation.
                        return qualifiedUse(argument, original.getAnnotationsField());
                    } else {
                        return argument;
                    }
                }
            }

            return super.visitTypeVariable(original, originalToCopy);
        }

        /**
         * Returns the qualified copy of {@code argument} with the annotations {@code annos}, as
         * described in {@link #substituteWithoutCopyingTypeArguments}. The copy of a type variable
         * or wildcard gets its bounds only in {@link #completeQualifiedUses}.
         *
         * @param argument a type argument
         * @param annos the primary annotations of a use of the type variable that {@code argument}
         *     replaces
         * @return a copy of {@code argument} with the annotations {@code annos}
         */
        private AnnotatedTypeMirror qualifiedUse(
                AnnotatedTypeMirror argument, AnnotationMirrorSet annos) {
            if (qualifiedUses == null) {
                qualifiedUses = new IdentityHashMap<>();
            }
            Map<AnnotationMirrorSet, AnnotatedTypeMirror> byAnnos =
                    qualifiedUses.computeIfAbsent(argument, k -> new HashMap<>(2));
            AnnotatedTypeMirror use = byAnnos.get(annos);
            if (use != null) {
                return use;
            }
            if (argument.getKind() == TypeKind.TYPEVAR || argument.getKind() == TypeKind.WILDCARD) {
                // The substitute for a use is a use, also if the argument is a declaration.
                use =
                        AnnotatedTypeMirror.createType(
                                argument.getUnderlyingType(), argument.atypeFactory, false);
                if (argument.getKind() == TypeKind.WILDCARD) {
                    AnnotatedWildcardType wildcard = (AnnotatedWildcardType) argument;
                    AnnotatedWildcardType copy = (AnnotatedWildcardType) use;
                    copy.setTypeVariable(wildcard.getTypeVariable());
                    if (wildcard.isTypeArgOfRawType()) {
                        copy.setTypeArgOfRawType();
                    }
                }
                use.addAnnotations(argument.getAnnotationsField());
                use.replaceAnnotations(annos);
                if (incomplete == null) {
                    incomplete = new IdentityHashMap<>();
                }
                incomplete.put(use, argument);
            } else {
                use = new QualifiedCopier().visit(argument);
                use.replaceAnnotations(annos);
            }
            byAnnos.put(new AnnotationMirrorSet(annos), use);
            return use;
        }

        /**
         * Sets the bounds of the qualified copies of type variables and wildcards made by this
         * visitor.
         */
        /*package-private*/ void completeQualifiedUses() {
            if (incomplete == null) {
                return;
            }
            while (!incomplete.isEmpty()) {
                complete(incomplete.keySet().iterator().next());
            }
        }

        /**
         * Sets the bounds of {@code use} to qualified copies of the bounds of the type argument it
         * is a copy of, if they are not set yet. Setting a bound applies the primary annotations of
         * {@code use} to the copy of the bound.
         *
         * @param use a qualified copy of a type variable or wildcard
         */
        private void complete(AnnotatedTypeMirror use) {
            if (incomplete == null) {
                return;
            }
            AnnotatedTypeMirror argument = incomplete.remove(use);
            if (argument == null) {
                return;
            }
            QualifiedCopier copier = new QualifiedCopier();
            if (argument.getKind() == TypeKind.TYPEVAR) {
                AnnotatedTypeVariable typeVarArgument = (AnnotatedTypeVariable) argument;
                AnnotatedTypeVariable typeVar = (AnnotatedTypeVariable) use;
                if (typeVarArgument.getUpperBoundField() != null) {
                    typeVar.setUpperBound(copier.visit(typeVarArgument.getUpperBoundField()));
                }
                if (typeVarArgument.getLowerBoundField() != null) {
                    typeVar.setLowerBound(copier.visit(typeVarArgument.getLowerBoundField()));
                }
            } else {
                AnnotatedWildcardType wildcardArgument = (AnnotatedWildcardType) argument;
                AnnotatedWildcardType wildcard = (AnnotatedWildcardType) use;
                if (wildcardArgument.getExtendsBoundField() != null) {
                    wildcard.setExtendsBound(
                            copier.visit(wildcardArgument.getExtendsBoundField()).asUse());
                }
                if (wildcardArgument.getSuperBoundField() != null) {
                    wildcard.setSuperBound(
                            copier.visit(wildcardArgument.getSuperBoundField()).asUse());
                }
            }
        }

        /**
         * Copies the parts of a type that a primary annotation is propagated to, and shares the
         * other parts with the original: see {@link #substituteWithoutCopyingTypeArguments}.
         */
        private class QualifiedCopier extends AnnotatedTypeCopier {

            /** Creates a QualifiedCopier. */
            QualifiedCopier() {
                super(true);
            }

            @Override
            public AnnotatedTypeMirror visitTypeVariable(
                    AnnotatedTypeVariable original,
                    IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy) {
                // The bound of a type argument can be a qualified copy of another type argument.
                complete(original);
                return super.visitTypeVariable(original, originalToCopy);
            }

            @Override
            public AnnotatedTypeMirror visitWildcard(
                    AnnotatedWildcardType original,
                    IdentityHashMap<AnnotatedTypeMirror, AnnotatedTypeMirror> originalToCopy) {
                complete(original);
                return super.visitWildcard(original, originalToCopy);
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
    }
}
