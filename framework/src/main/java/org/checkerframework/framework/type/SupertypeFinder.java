package org.checkerframework.framework.type;

import com.sun.source.tree.AnnotatedTypeTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ParameterizedTypeTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.TreePath;
import com.sun.tools.javac.code.Attribute;
import com.sun.tools.javac.code.Flags;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.TargetType;
import com.sun.tools.javac.code.TypeAnnotationPosition;
import com.sun.tools.javac.code.TypeAnnotationPosition.TypePathEntryKind;

import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedArrayType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedDeclaredType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedPrimitiveType;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedTypeVariable;
import org.checkerframework.framework.type.AnnotatedTypeMirror.AnnotatedWildcardType;
import org.checkerframework.framework.type.visitor.SimpleAnnotatedTypeVisitor;
import org.checkerframework.framework.util.AnnotatedTypes;
import org.checkerframework.javacutil.AnnotationMirrorSet;
import org.checkerframework.javacutil.BugInCF;
import org.checkerframework.javacutil.ElementUtils;
import org.checkerframework.javacutil.TreeUtils;
import org.checkerframework.javacutil.TypesUtils;

import java.io.Serializable;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.util.Types;

/**
 * Finds the direct supertypes of an input AnnotatedTypeMirror. See <a
 * href="https://docs.oracle.com/javase/specs/jls/se17/html/jls-4.html#jls-4.10.2">JLS section
 * 4.10.2</a>.
 *
 * @see Types#directSupertypes(TypeMirror)
 */
final class SupertypeFinder {

    /** Do not instantiate. */
    private SupertypeFinder() {
        throw new AssertionError("Class SupertypeFinder cannot be instantiated.");
    }

    // Version of method below for declared types
    /**
     * See {@link Types#directSupertypes(TypeMirror)}.
     *
     * @param type the type whose supertypes to return
     * @return the immediate supertypes of {@code type}
     * @see Types#directSupertypes(TypeMirror)
     */
    public static List<AnnotatedDeclaredType> directSupertypes(AnnotatedDeclaredType type) {
        SupertypeFindingVisitor supertypeFindingVisitor =
                new SupertypeFindingVisitor(type.atypeFactory);
        List<AnnotatedDeclaredType> supertypes =
                supertypeFindingVisitor.visitDeclared(type.asUse(), null);
        type.atypeFactory.postDirectSuperTypes(type, supertypes);
        return supertypes;
    }

    // Version of method above for all types
    /**
     * See {@link Types#directSupertypes(TypeMirror)}.
     *
     * @param type the type whose supertypes to return
     * @return the immediate supertypes of {@code type}
     * @see Types#directSupertypes(TypeMirror)
     */
    public static final List<? extends AnnotatedTypeMirror> directSupertypes(
            AnnotatedTypeMirror type) {
        SupertypeFindingVisitor supertypeFindingVisitor =
                new SupertypeFindingVisitor(type.atypeFactory);
        List<? extends AnnotatedTypeMirror> supertypes = supertypeFindingVisitor.visit(type, null);
        type.atypeFactory.postDirectSuperTypes(type, supertypes);
        return supertypes;
    }

    /**
     * Returns the type tree without the annotations and type arguments of the class it names, as
     * {@code Outer<A>.Inner} for {@code Outer<A>.@X Inner<B>}.
     *
     * @param tree a type tree
     * @return {@code tree} without the annotations and type arguments of the class it names
     */
    /*package-private*/ static Tree withoutAnnotationsAndTypeArguments(Tree tree) {
        if (tree instanceof AnnotatedTypeTree) {
            tree = ((AnnotatedTypeTree) tree).getUnderlyingType();
        }
        if (tree instanceof ParameterizedTypeTree) {
            tree = ((ParameterizedTypeTree) tree).getType();
        }
        if (tree instanceof AnnotatedTypeTree) {
            tree = ((AnnotatedTypeTree) tree).getUnderlyingType();
        }
        return tree;
    }

    /** Computes the direct supertypes of annotated types. */
    private static class SupertypeFindingVisitor
            extends SimpleAnnotatedTypeVisitor<List<? extends AnnotatedTypeMirror>, Void> {

        /** Types util class. */
        private final Types types;

        /** Annotated type factory. */
        private final AnnotatedTypeFactory atypeFactory;

        /**
         * Creates a {@code SupertypeFindingVisitor}.
         *
         * @param atypeFactory annotated type factory
         */
        SupertypeFindingVisitor(AnnotatedTypeFactory atypeFactory) {
            this.atypeFactory = atypeFactory;
            this.types = atypeFactory.types;
        }

        @Override
        public List<AnnotatedTypeMirror> defaultAction(AnnotatedTypeMirror t, Void p) {
            return Collections.emptyList();
        }

        /**
         * Primitive Rules:
         *
         * <pre>{@code
         * double >1 float
         * float >1 long
         * long >1 int
         * int >1 char
         * int >1 short
         * short >1 byte
         * }</pre>
         *
         * For easiness:
         *
         * <pre>{@code
         * boxed(primitiveType) >: primitiveType
         * }</pre>
         */
        @Override
        public List<AnnotatedTypeMirror> visitPrimitive(AnnotatedPrimitiveType type, Void p) {
            List<AnnotatedTypeMirror> superTypes = new ArrayList<>(1);
            AnnotationMirrorSet annotations = type.getAnnotationsField();

            // Find Boxed type
            TypeElement boxed = types.boxedClass(type.getUnderlyingType());
            AnnotatedDeclaredType boxedType = atypeFactory.getAnnotatedType(boxed);
            boxedType.replaceAnnotations(annotations);
            superTypes.add(boxedType);

            TypeKind superPrimitiveType = null;

            if (type.getKind() == TypeKind.BOOLEAN) {
                // Nothing
            } else if (type.getKind() == TypeKind.BYTE) {
                superPrimitiveType = TypeKind.SHORT;
            } else if (type.getKind() == TypeKind.CHAR) {
                superPrimitiveType = TypeKind.INT;
            } else if (type.getKind() == TypeKind.DOUBLE) {
                // Nothing
            } else if (type.getKind() == TypeKind.FLOAT) {
                superPrimitiveType = TypeKind.DOUBLE;
            } else if (type.getKind() == TypeKind.INT) {
                superPrimitiveType = TypeKind.LONG;
            } else if (type.getKind() == TypeKind.LONG) {
                superPrimitiveType = TypeKind.FLOAT;
            } else if (type.getKind() == TypeKind.SHORT) {
                superPrimitiveType = TypeKind.INT;
            } else {
                assert false : "Forgot the primitive " + type;
            }

            if (superPrimitiveType != null) {
                AnnotatedPrimitiveType superPrimitive =
                        (AnnotatedPrimitiveType)
                                atypeFactory.toAnnotatedType(
                                        types.getPrimitiveType(superPrimitiveType), false);
                superPrimitive.addAnnotations(annotations);
                superTypes.add(superPrimitive);
            }

            return superTypes;
        }

        @Override
        public List<AnnotatedDeclaredType> visitDeclared(AnnotatedDeclaredType type, Void p) {
            TypeElement typeElement = (TypeElement) type.getUnderlyingType().asElement();

            if (type.getTypeArguments().size() != typeElement.getTypeParameters().size()) {
                if (!type.isUnderlyingTypeRaw()) {
                    throw new BugInCF(
                            "AnnotatedDeclaredType's element has a different number of type"
                                    + " parameters than type.%ntype=%s%nelement=%s",
                            type, typeElement);
                }
            }
            List<AnnotatedDeclaredType> supertypes = new ArrayList<>();
            // javac erases the tree of a class when it desugars the class or one of its
            // subclasses. It usually discards the erased tree, but keeps the tree of a class that
            // it does not generate a class file for, such as a superclass that it reads from the
            // source path when -implicit:none is given. The header of an erased tree does not
            // have the type arguments of the supertypes, so use the element instead, as for a
            // class without a tree. Read flags_field rather than flags(), which can complete the
            // symbol.
            boolean isErased =
                    (((Symbol.ClassSymbol) typeElement).flags_field & Flags.TYPE_TRANSLATED) != 0;
            ClassTree classTree = isErased ? null : atypeFactory.trees.getTree(typeElement);
            if (classTree != null) {
                supertypes.addAll(supertypesFromTree(type, classTree));
            } else {
                supertypes.addAll(supertypesFromElement(type, typeElement));
            }

            if (typeElement.getKind() == ElementKind.ANNOTATION_TYPE) {
                TypeElement jlaElement =
                        atypeFactory.elements.getTypeElement(Annotation.class.getCanonicalName());
                AnnotatedDeclaredType jlaAnnotation = atypeFactory.fromElement(jlaElement);
                jlaAnnotation.addAnnotations(type.getAnnotationsField());
                supertypes.add(jlaAnnotation);
            }

            Map<TypeVariable, AnnotatedTypeMirror> typeVarToTypeArg = getTypeVarToTypeArg(type);

            List<AnnotatedDeclaredType> superTypesNew = new ArrayList<>();
            for (AnnotatedDeclaredType dt : supertypes) {
                type.atypeFactory.initializeAtm(dt);
                superTypesNew.add(
                        (AnnotatedDeclaredType)
                                atypeFactory
                                        .getTypeVarSubstitutor()
                                        .substitute(typeVarToTypeArg, dt));
            }
            if (typeElement.getKind() == ElementKind.CLASS
                    && !superTypesNew.isEmpty()
                    && superTypesNew.get(0).getEnclosingType() != null) {
                // The superclass is an inner class.
                AnnotatedDeclaredType superclass = superTypesNew.get(0);
                if (classTree == null) {
                    // The element does not record how the superclass was written, except for its
                    // annotations. Keep the types that are known to be written, and use the
                    // enclosing instance for the types that enclose them.
                    AnnotatedDeclaredType written =
                            outermostTypeWithAnnotatedArgument(
                                    (Symbol.ClassSymbol) typeElement, superclass);
                    adaptSuperclassEnclosingType(type, written, null);
                } else if (ElementUtils.isAnonymous(typeElement)) {
                    adaptSuperclassEnclosingType(
                            type, superclass, explicitEnclosingInstanceType(classTree));
                } else if (classTree.getExtendsClause() != null) {
                    Tree extendsName =
                            withoutAnnotationsAndTypeArguments(classTree.getExtendsClause());
                    if (!writesEnclosingTypeArguments(extendsName)) {
                        // For a qualified name Q.Inner, the superclass is Inner as a member of Q.
                        AnnotatedDeclaredType qualifier =
                                extendsName instanceof MemberSelectTree
                                        ? classNameType(
                                                ((MemberSelectTree) extendsName).getExpression())
                                        : null;
                        adaptSuperclassEnclosingType(type, superclass, qualifier);
                    }
                }
            }

            return superTypesNew;
        }

        /**
         * Sets the enclosing type of the superclass of a class to the type of the enclosing
         * instance of the superclass.
         *
         * <p>The superclass of a class that extends an inner class, as in {@code class Sub extends
         * Inner} or {@code outer.new Inner() {}}, is {@code Inner} as a member of the type of its
         * enclosing instance: the type of {@code outer}, or, without an explicit enclosing
         * instance, the innermost enclosing type of the class that is a subclass of the enclosing
         * class of {@code Inner} (JLS 8.1.3, 15.9.2). The type created from the class tree has the
         * defaulted annotations of the Java type instead. Without this method, in a class that
         * extends {@code Outer<@Nullable String>}, the superclass of {@code class Sub extends
         * Inner} would be {@code Outer<@NonNull String>.Inner}, and an {@code Outer<@Nullable
         * String>.Inner} would not be a supertype of {@code outer.new Inner() {}} when {@code
         * outer} has type {@code Outer<@Nullable String>}.
         *
         * @param type the type of a class
         * @param superclass the superclass of {@code type}, or a type that encloses it;
         *     side-effected by this method
         * @param memberOf the type that the superclass is a member of, if it is known from the
         *     source: the type of the explicit enclosing instance of an anonymous class instance
         *     creation, or the type of the qualifier {@code Q} of a superclass written as {@code
         *     Q.Inner}; otherwise null
         */
        private void adaptSuperclassEnclosingType(
                AnnotatedDeclaredType type,
                AnnotatedDeclaredType superclass,
                @Nullable AnnotatedTypeMirror memberOf) {
            AnnotatedDeclaredType superclassEnclosing = superclass.getEnclosingType();
            if (superclassEnclosing == null) {
                return;
            }
            AnnotatedDeclaredType enclosing;
            if (memberOf instanceof AnnotatedDeclaredType) {
                enclosing = (AnnotatedDeclaredType) memberOf;
            } else {
                // Without an explicit enclosing instance, the enclosing instance of the
                // superclass is the innermost enclosing instance, other than the class itself, of
                // a subclass of the superclass's enclosing class, which need not be the class's
                // own enclosing instance (JLS 8.8.7.1). The search starts from the enclosing type,
                // which excludes the class itself.
                enclosing =
                        AnnotatedTypes.innermostEnclosingSubtype(
                                type.getEnclosingType(),
                                superclassEnclosing.getUnderlyingType(),
                                types);
                if (enclosing == null) {
                    // No enclosing instance is a subclass, as for a class in a static context:
                    // the simple name of the superclass is the member of the innermost lexically
                    // enclosing class that is a subclass of the superclass's enclosing class.
                    enclosing =
                            lexicallyEnclosingSubtype(
                                    (TypeElement) type.getUnderlyingType().asElement(),
                                    superclassEnclosing.getUnderlyingType());
                }
                if (enclosing == null) {
                    return;
                }
            }
            TypeMirror enclosingAsSuper =
                    TypesUtils.asSuper(
                            enclosing.getUnderlyingType(),
                            superclassEnclosing.getUnderlyingType(),
                            atypeFactory.getProcessingEnv());
            // Only replace the enclosing type if it is the same Java type, that is, if the
            // enclosing type of `type` is the type of the enclosing instance of the superclass.
            if (enclosingAsSuper == null
                    || !types.isSameType(
                            enclosingAsSuper, superclassEnclosing.getUnderlyingType())) {
                return;
            }
            superclass.setEnclosingType(
                    AnnotatedTypes.asSuper(atypeFactory, enclosing, superclassEnclosing));
        }

        /**
         * Returns the type of the explicit enclosing instance of the instance creation of an
         * anonymous class, as {@code outer} in {@code outer.new Inner() {}}, or null if there is
         * none.
         *
         * @param classTree the body of an anonymous class
         * @return the type of the explicit enclosing instance, or null
         */
        private @Nullable AnnotatedTypeMirror explicitEnclosingInstanceType(ClassTree classTree) {
            TreePath path = atypeFactory.getPath(classTree);
            Tree parent = path == null ? null : path.getParentPath().getLeaf();
            if (!(parent instanceof NewClassTree)) {
                return null;
            }
            NewClassTree newClass = (NewClassTree) parent;
            return TreeUtils.getEnclosingExpression(newClass) == null
                    ? null
                    : atypeFactory.getReceiverType(newClass);
        }

        /**
         * Returns the type of the class that a class name denotes, or null if it does not denote a
         * class. For a name {@code Sub.Mid} of an inner class {@code Mid}, the result is {@code
         * Mid} as a member of {@code Sub}, whose enclosing type is {@code Sub} as a subtype of the
         * class that declares {@code Mid}.
         *
         * @param name a class name, possibly qualified
         * @return the type of the class that {@code name} denotes, or null
         */
        private @Nullable AnnotatedDeclaredType classNameType(Tree name) {
            Tree tree = withoutAnnotationsAndTypeArguments(name);
            if (!(TreeUtils.elementFromTree(tree) instanceof TypeElement)) {
                return null;
            }
            // A fresh type, which this method may side-effect.
            AnnotatedDeclaredType result =
                    (AnnotatedDeclaredType) atypeFactory.getAnnotatedTypeFromTypeTree(tree);
            AnnotatedDeclaredType enclosing = result.getEnclosingType();
            if (tree instanceof MemberSelectTree && enclosing != null) {
                AnnotatedDeclaredType qualifier =
                        classNameType(((MemberSelectTree) tree).getExpression());
                if (qualifier != null) {
                    TypeMirror qualifierAsSuper =
                            TypesUtils.asSuper(
                                    qualifier.getUnderlyingType(),
                                    enclosing.getUnderlyingType(),
                                    atypeFactory.getProcessingEnv());
                    if (qualifierAsSuper != null
                            && types.isSameType(qualifierAsSuper, enclosing.getUnderlyingType())) {
                        result.setEnclosingType(
                                AnnotatedTypes.asSuper(atypeFactory, qualifier, enclosing));
                    }
                }
            }
            return result;
        }

        /**
         * Returns the declared type of the innermost class that lexically encloses {@code element}
         * and is a subclass of {@code enclosingClass}, or null if there is none. Unlike {@link
         * AnnotatedTypes#innermostEnclosingSubtype}, which follows enclosing instances, this
         * follows lexically enclosing classes, so it also finds the class whose member an inner
         * superclass is for a class in a static context, which has no enclosing instance.
         *
         * @param element a class
         * @param enclosingClass the enclosing class of an inner superclass of {@code element}
         * @return the declared type of the innermost lexically enclosing subclass, or null
         */
        private @Nullable AnnotatedDeclaredType lexicallyEnclosingSubtype(
                TypeElement element, TypeMirror enclosingClass) {
            for (TypeElement outer = ElementUtils.strictEnclosingTypeElement(element);
                    outer != null;
                    outer = ElementUtils.strictEnclosingTypeElement(outer)) {
                if (TypesUtils.isErasedSubtype(outer.asType(), enclosingClass, types)) {
                    return atypeFactory.getAnnotatedType(outer);
                }
            }
            return null;
        }

        /**
         * Returns true if the given superclass name writes type arguments of an enclosing type, as
         * {@code Outer<String>.Inner} or {@code Outer<String>.Mid.Inner}.
         *
         * @param name the name of a superclass, without the annotations and type arguments of the
         *     named class
         * @return true if {@code name} writes type arguments of an enclosing type
         */
        private static boolean writesEnclosingTypeArguments(Tree name) {
            Tree tree = name;
            while (tree instanceof MemberSelectTree) {
                Tree qualifier = ((MemberSelectTree) tree).getExpression();
                if (qualifier instanceof AnnotatedTypeTree) {
                    qualifier = ((AnnotatedTypeTree) qualifier).getUnderlyingType();
                }
                if (qualifier instanceof ParameterizedTypeTree) {
                    return true;
                }
                tree = qualifier;
            }
            return false;
        }

        /**
         * Returns the outermost type, among the superclass of a class and its enclosing types, that
         * has a type argument with an annotation in the extends clause of the class, or the
         * superclass if there is none. For {@code Outer<@Nullable String>.Inner}, that is {@code
         * Outer<@Nullable String>}. The type arguments of the result are written in the clause, but
         * those of the types that enclose it need not be, as in {@code Mid<@Nullable String>.Inner}
         * for an inner class {@code Mid} of {@code Outer}.
         *
         * <p>This is the counterpart of {@link #writesEnclosingTypeArguments} for a class without a
         * tree. It considers the annotations of all type systems.
         *
         * @param subclass a class
         * @param superclass the superclass of {@code subclass}
         * @return the outermost type with an annotated type argument, or {@code superclass}
         */
        private static AnnotatedDeclaredType outermostTypeWithAnnotatedArgument(
                Symbol.ClassSymbol subclass, AnnotatedDeclaredType superclass) {
            // The superclass and its enclosing types, from the innermost to the outermost.
            List<AnnotatedDeclaredType> levels = new ArrayList<>();
            for (AnnotatedDeclaredType level = superclass;
                    level != null;
                    level = level.getEnclosingType()) {
                levels.add(level);
            }
            int result = 0;
            for (Attribute.TypeCompound anno : subclass.getRawTypeAttributes()) {
                TypeAnnotationPosition position = anno.getPosition();
                // The index of the superclass is -1, which javac 8 reads from a class file as
                // 0xffff (JDK-8164519).
                if (position.type != TargetType.CLASS_EXTENDS
                        || (position.type_index != -1 && position.type_index != 0xffff)) {
                    continue;
                }
                // The path starts at the outermost type, and has one INNER_TYPE for each step to a
                // more deeply nested type.
                int level = levels.size() - 1;
                for (TypeAnnotationPosition.TypePathEntry entry : position.location) {
                    if (entry.tag != TypePathEntryKind.INNER_TYPE) {
                        result = Math.max(result, level);
                        break;
                    }
                    level--;
                }
            }
            return levels.get(result);
        }

        /**
         * Creates a mapping from a type parameter to its corresponding annotated type argument for
         * all type parameters of {@code type}, its enclosing types, and all super types of all
         * {@code type}'s enclosing types.
         *
         * <p>It does not get the type parameters of the supertypes of {@code type} because the
         * result of this method is used to substitute the type arguments of the supertypes of
         * {@code type}.
         *
         * @param type a type
         * @return a mapping from each type parameter to its corresponding annotated type argument
         */
        private Map<TypeVariable, AnnotatedTypeMirror> getTypeVarToTypeArg(
                AnnotatedDeclaredType type) {
            Map<TypeVariable, AnnotatedTypeMirror> mapping = new HashMap<>();
            // addTypeVarsFromEnclosingTypes can't be called with `type` because it calls
            // `directSupertypes(types)`, which then calls this method. Add the type variables from
            // `type` and then call addTypeVarsFromEnclosingTypes on the enclosing type.
            addTypeVariablesToMapping(type, mapping);
            addTypeVarsFromEnclosingTypes(type.getEnclosingType(), mapping);
            return mapping;
        }

        /**
         * Adds a mapping from a type parameter to its corresponding annotated type argument for all
         * type parameters of {@code type}.
         *
         * @param type a type
         * @param mapping type variable to type argument map; side-effected by this method
         */
        private void addTypeVariablesToMapping(
                AnnotatedDeclaredType type, Map<TypeVariable, AnnotatedTypeMirror> mapping) {
            TypeElement enclosingTypeElement = (TypeElement) type.getUnderlyingType().asElement();
            List<? extends TypeParameterElement> typeParams =
                    enclosingTypeElement.getTypeParameters();
            List<AnnotatedTypeMirror> typeArgs = type.getTypeArguments();
            for (int i = 0, n = typeArgs.size(); i < n; ++i) {
                AnnotatedTypeMirror typArg = typeArgs.get(i);
                TypeParameterElement ele = typeParams.get(i);
                mapping.put((TypeVariable) ele.asType(), typArg);
            }
        }

        /**
         * Adds a mapping from a type parameter to its corresponding annotated type argument for all
         * type parameters of {@code enclosing} and its enclosing types. This method recurs on all
         * the super types of {@code enclosing}.
         *
         * @param mapping type variable to type argument map; side-effected by this method
         * @param enclosing a type
         */
        private void addTypeVarsFromEnclosingTypes(
                AnnotatedDeclaredType enclosing, Map<TypeVariable, AnnotatedTypeMirror> mapping) {
            while (enclosing != null) {
                addTypeVariablesToMapping(enclosing, mapping);
                // The cached supertypes: computing them uncached here walks the enclosing types of
                // `enclosing` again, which made this exponential in the nesting depth.
                for (AnnotatedDeclaredType enclSuper : enclosing.directSupertypes()) {
                    addTypeVarsFromEnclosingTypes(enclSuper, mapping);
                }
                enclosing = enclosing.getEnclosingType();
            }
        }

        private List<AnnotatedDeclaredType> supertypesFromElement(
                AnnotatedDeclaredType type, TypeElement typeElement) {
            List<AnnotatedDeclaredType> supertypes = new ArrayList<>();
            boolean skipFirst = false;
            // Find the super types: Start with enums and superclass
            if (typeElement.getKind() == ElementKind.ENUM) {
                supertypes.add(createEnumSuperType(type, typeElement));
            } else if (typeElement.getSuperclass().getKind() != TypeKind.NONE
                    && typeElement.getSuperclass().getKind() != TypeKind.ERROR) {
                DeclaredType superClass = (DeclaredType) typeElement.getSuperclass();
                AnnotatedDeclaredType dt =
                        (AnnotatedDeclaredType) atypeFactory.toAnnotatedType(superClass, false);
                supertypes.add(dt);

            } else if (!ElementUtils.isObject(typeElement)) {
                // createTypeOfObject uses fromElement, which already fully defaults the type.
                supertypes.add(AnnotatedTypeMirror.createTypeOfObject(atypeFactory));
                skipFirst = true;
            }

            for (TypeMirror st : typeElement.getInterfaces()) {
                if (st.getKind() == TypeKind.ERROR) {
                    // This can happen while parsing the JDK.
                    continue;
                }
                if (type.isUnderlyingTypeRaw()) {
                    st = types.erasure(st);
                }
                AnnotatedDeclaredType ast =
                        (AnnotatedDeclaredType) atypeFactory.toAnnotatedType(st, false);
                supertypes.add(ast);
                if (type.isUnderlyingTypeRaw()) {
                    if (st.getKind() == TypeKind.DECLARED) {
                        List<? extends TypeMirror> typeArgs =
                                ((DeclaredType) st).getTypeArguments();
                        List<AnnotatedTypeMirror> annotatedTypeArgs = ast.getTypeArguments();
                        for (int i = 0; i < typeArgs.size(); i++) {
                            atypeFactory.addComputedTypeAnnotations(
                                    types.asElement(typeArgs.get(i)), annotatedTypeArgs.get(i));
                        }
                    }
                }
            }
            ElementAnnotationApplier.annotateSupers(supertypes, typeElement);

            if (type.isUnderlyingTypeRaw()) {
                for (AnnotatedDeclaredType adt : supertypes) {
                    adt.setIsUnderlyingTypeRaw();
                }
            }

            // The supertypes are written in the declaration of typeElement, so they get the
            // defaults of that class, as the supertypes from the class tree do.
            for (int i = 0; i < supertypes.size(); i++) {
                if (i == 0 && skipFirst) {
                    continue;
                }
                AnnotatedDeclaredType adt = supertypes.get(i);
                atypeFactory.addComputedTypeAnnotations(typeElement, adt);
            }
            return supertypes;
        }

        private List<AnnotatedDeclaredType> supertypesFromTree(
                AnnotatedDeclaredType type, ClassTree classTree) {
            List<AnnotatedDeclaredType> supertypes = new ArrayList<>();
            TypeElement elem = TreeUtils.elementFromDeclaration(classTree);
            if (classTree.getExtendsClause() != null) {
                AnnotatedDeclaredType adt =
                        (AnnotatedDeclaredType)
                                atypeFactory.getAnnotatedTypeFromHeaderTypeTree(
                                        classTree.getExtendsClause(), elem);
                supertypes.add(adt);
            } else if (!ElementUtils.isObject(elem)) {
                if (classTree.getKind().name().contentEquals("RECORD")) {
                    supertypes.add(AnnotatedTypeMirror.createTypeOfRecord(atypeFactory));
                } else {
                    supertypes.add(AnnotatedTypeMirror.createTypeOfObject(atypeFactory));
                }
            }

            for (Tree implemented : classTree.getImplementsClause()) {
                AnnotatedDeclaredType adt =
                        (AnnotatedDeclaredType)
                                atypeFactory.getAnnotatedTypeFromHeaderTypeTree(implemented, elem);
                supertypes.add(adt);
            }

            NewClassTree anonymousDiamond = atypeFactory.getAnonymousDiamondCreation(type);
            if (anonymousDiamond != null) {
                // javac's supertype of `new C<>(args) {...}` has defaulted type arguments. Use the
                // type arguments inferred from the creation expression instead.
                AnnotatedDeclaredType inferred =
                        atypeFactory.getAnonymousDiamondSupertype(anonymousDiamond);
                if (inferred != null) {
                    int index = classTree.getExtendsClause() != null ? 0 : supertypes.size() - 1;
                    supertypes.set(index, inferred);
                }
            }

            if (elem.getKind() == ElementKind.ENUM) {
                // createEnumSuperType does not apply defaults, unlike
                // getAnnotatedTypeFromHeaderTypeTree for the supertypes above.
                AnnotatedDeclaredType enumSuperType = createEnumSuperType(type, elem);
                atypeFactory.addComputedTypeAnnotations(elem, enumSuperType);
                supertypes.add(enumSuperType);
            }
            if (type.isUnderlyingTypeRaw()) {
                for (AnnotatedDeclaredType adt : supertypes) {
                    adt.setIsUnderlyingTypeRaw();
                }
            }
            return supertypes;
        }

        /**
         * All enums implicitly extend {@code Enum<MyEnum>}, where {@code MyEnum} is the type of the
         * enum. This method creates the AnnotatedTypeMirror for {@code Enum<MyEnum>} where the
         * annotation on {@code MyEnum} is copied from the annotation on the upper bound of the type
         * argument to Enum. For example, {@code class Enum<E extend @HERE Enum<E>>}.
         *
         * @param type annotated type of an enum
         * @param elem element corresponding to {@code type}
         * @return enum super type
         */
        private AnnotatedDeclaredType createEnumSuperType(
                AnnotatedDeclaredType type, TypeElement elem) {
            DeclaredType dt = (DeclaredType) elem.getSuperclass();
            AnnotatedDeclaredType adt =
                    (AnnotatedDeclaredType) atypeFactory.toAnnotatedType(dt, false);
            for (AnnotatedTypeMirror t : adt.getTypeArguments()) {
                // If the type argument of super is the same as the input type
                if (atypeFactory.types.isSameType(
                        t.getUnderlyingType(), type.getUnderlyingType())) {
                    t.addAnnotations(type.primaryAnnotations);
                }
            }
            adt.addAnnotations(type.getAnnotationsField());
            return adt;
        }

        /**
         * <pre>{@code
         * For type = A[ ] ==>
         *  Object >: A[ ]
         *  Clonable >: A[ ]
         *  java.io.Serializable >: A[ ]
         *
         * if A is reference type, then also
         *  B[ ] >: A[ ] for any B[ ] >: A[ ]
         * }</pre>
         */
        @Override
        public List<AnnotatedTypeMirror> visitArray(AnnotatedArrayType type, Void p) {
            List<AnnotatedTypeMirror> superTypes = new ArrayList<>();
            AnnotationMirrorSet annotations = type.getAnnotationsField();
            AnnotatedTypeMirror objectType = atypeFactory.getAnnotatedType(Object.class);
            objectType.addAnnotations(annotations);
            superTypes.add(objectType);

            AnnotatedTypeMirror cloneableType = atypeFactory.getAnnotatedType(Cloneable.class);
            cloneableType.addAnnotations(annotations);
            superTypes.add(cloneableType);

            AnnotatedTypeMirror serializableType =
                    atypeFactory.getAnnotatedType(Serializable.class);
            serializableType.addAnnotations(annotations);
            superTypes.add(serializableType);

            for (AnnotatedTypeMirror sup : type.getComponentType().directSupertypes()) {
                ArrayType arrType = atypeFactory.types.getArrayType(sup.getUnderlyingType());
                AnnotatedArrayType aarrType =
                        (AnnotatedArrayType) atypeFactory.toAnnotatedType(arrType, false);
                aarrType.setComponentType(sup);
                aarrType.addAnnotations(annotations);
                superTypes.add(aarrType);
            }

            return superTypes;
        }

        @Override
        public List<AnnotatedTypeMirror> visitTypeVariable(AnnotatedTypeVariable type, Void p) {
            return Collections.singletonList(type.getUpperBound().deepCopy());
        }

        @Override
        public List<AnnotatedTypeMirror> visitWildcard(AnnotatedWildcardType type, Void p) {
            return Collections.singletonList(type.getExtendsBound().deepCopy());
        }
    }
}
