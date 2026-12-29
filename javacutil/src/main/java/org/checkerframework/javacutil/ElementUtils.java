package org.checkerframework.javacutil;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewClassTree;
import com.sun.tools.javac.code.Flags;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import com.sun.tools.javac.code.Symbol.MethodSymbol;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.model.JavacTypes;
import com.sun.tools.javac.processing.JavacProcessingEnvironment;
import com.sun.tools.javac.util.Context;

import org.checkerframework.checker.interning.qual.Interned;
import org.checkerframework.checker.nullness.qual.NonNull;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.checker.signature.qual.BinaryName;
import org.checkerframework.checker.signature.qual.CanonicalName;
import org.plumelib.util.ArraySet;
import org.plumelib.util.CollectionsPlume;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.WeakHashMap;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.Name;
import javax.lang.model.element.NestingKind;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.QualifiedNameable;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.JavaFileObject;

/**
 * Utility methods for analyzing {@code Element}s. This complements {@link Elements}, providing
 * functionality that it does not.
 */
public class ElementUtils {

    // Class cannot be instantiated.
    private ElementUtils() {
        throw new AssertionError("Class ElementUtils cannot be instantiated.");
    }

    /**
     * Cache mapping an {@link Element} (typically a {@link TypeElement} or {@link PackageElement})
     * to the interned, canonical name String form of its qualified name.
     */
    // TODO: evaluate using an IdentityHashMap instead. Would it be a problem to keep all Elements
    // around?
    private static final Map<Element, @CanonicalName @Interned String> qualifiedNameCache =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Cache mapping a class's source file object to whether it is a source file being compiled. See
     * {@link #isElementFromSourceCodeImpl}: the answer depends only on the file object, and
     * computing it constructs a {@link java.net.URI}, which is expensive relative to the frequent
     * calls.
     */
    private static final Map<JavaFileObject, Boolean> isCompiledSourceFileCache =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** The value of Flags.COMPACT_RECORD_CONSTRUCTOR which does not exist in Java 9 or 11. */
    private static final long Flags_COMPACT_RECORD_CONSTRUCTOR = 1L << 51;

    /** The value of Flags.GENERATED_MEMBER which does not exist in Java 9 or 11. */
    private static final long Flags_GENERATED_MEMBER = 16777216;

    /**
     * Returns the innermost type element that is, or encloses, the given element.
     *
     * <p>Note that in this code:
     *
     * <pre>{@code
     * class Outer {
     *   static class Inner {  }
     * }
     * }</pre>
     *
     * {@code Inner} has no enclosing type, but this method returns {@code Outer}.
     *
     * @param elem the enclosed element of a class
     * @return the innermost type element (possibly the argument itself), or null if {@code elem} is
     *     not, and is not enclosed by, a type element
     */
    public static @Nullable TypeElement enclosingTypeElement(Element elem) {
        Element result = elem;
        while (result != null && !isTypeElement(result)) {
            result = result.getEnclosingElement();
        }
        return (TypeElement) result;
    }

    /**
     * Returns the innermost type element enclosing the given element, that is different from the
     * element itself. By contrast, {@link #enclosingTypeElement} returns its argument if the
     * argument is a type element.
     *
     * @param elem the enclosed element of a class
     * @return the innermost type element, or null if no type element encloses {@code elem}
     */
    public static @Nullable TypeElement strictEnclosingTypeElement(Element elem) {
        Element enclosingElement = elem.getEnclosingElement();
        if (enclosingElement == null) {
            return null;
        }

        return enclosingTypeElement(enclosingElement);
    }

    /**
     * Returns the top-level type element that contains {@code element}.
     *
     * @param element the element whose enclosing tye element to find
     * @return a type element containing {@code element} that isn't contained in another class
     */
    public static TypeElement toplevelEnclosingTypeElement(Element element) {
        TypeElement result = enclosingTypeElement(element);
        if (result == null) {
            return (TypeElement) element;
        }

        TypeElement enclosing = strictEnclosingTypeElement(result);
        while (enclosing != null) {
            result = enclosing;
            enclosing = strictEnclosingTypeElement(enclosing);
        }

        return result;
    }

    /**
     * Returns the binary name of the class enclosing {@code executableElement}.
     *
     * @param executableElement the ExecutableElement
     * @return the binary name of the class enclosing {@code executableElement}
     */
    public static @BinaryName String getEnclosingClassName(ExecutableElement executableElement) {
        return getBinaryName(((MethodSymbol) executableElement).enclClass());
    }

    /**
     * Returns the binary name of the class enclosing {@code variableElement}.
     *
     * @param variableElement the VariableElement
     * @return the binary name of the class enclosing {@code variableElement}
     */
    public static @BinaryName String getEnclosingClassName(VariableElement variableElement) {
        TypeElement enclosingType = enclosingTypeElement(variableElement);
        if (enclosingType == null) {
            throw new BugInCF("enclosingTypeElement(%s) is null", variableElement);
        }
        return getBinaryName(enclosingType);
    }

    /**
     * Returns the innermost package element enclosing the given element. The same effect as {@link
     * javax.lang.model.util.Elements#getPackageOf(Element)}. Returns the element itself if it is a
     * package.
     *
     * @param elem the enclosed element of a package
     * @return the innermost package element
     */
    public static PackageElement enclosingPackage(Element elem) {
        Element result = elem;
        while (result != null && result.getKind() != ElementKind.PACKAGE) {
            result = result.getEnclosingElement();
        }
        return (PackageElement) result;
    }

    /**
     * Returns the "parent" package element for the given package element. For package "A.B" it
     * gives "A". For package "A" it gives null, not the the default package. For the default
     * package it returns null.
     *
     * <p>Note that packages are not enclosed within each other, we have to manually climb the
     * namespaces. Calling "enclosingPackage" on a package element returns the package element
     * itself again.
     *
     * @param elem the package to start from
     * @param elements the element
     * @return the parent package element or {@code null}
     */
    public static @Nullable PackageElement parentPackage(PackageElement elem, Elements elements) {
        // Fast path: javac's PackageSymbol exposes its enclosing package directly via 'owner',
        // avoiding the Elements#getPackageElement(String) call below.
        //
        // The parent of a top-level package is null.  In javac, the owner of a top-level package
        // is the root/unnamed package -- a RootPackageSymbol, which is itself a PackageSymbol but
        // has an empty qualified name -- or, in module mode, the enclosing ModuleSymbol.  Neither
        // is a real parent package, so return null in those cases to preserve the contract that
        // the parent of a top-level package is null.  (Without the empty-name check, every
        // top-level package would incorrectly report the unnamed package as its parent.)
        if (elem instanceof Symbol.PackageSymbol) {
            Symbol owner = ((Symbol.PackageSymbol) elem).owner;
            if (owner instanceof Symbol.PackageSymbol) {
                PackageElement ownerPackage = (PackageElement) owner;
                if (ownerPackage.getQualifiedName().length() != 0) {
                    return ownerPackage;
                }
            }
            return null;
        }
        // Fallback for non-javac PackageElement implementations.
        String fqnstart = getQualifiedName(elem);
        String fqn = fqnstart;
        if (fqn != null && !fqn.isEmpty()) {
            int dotPos = fqn.lastIndexOf('.');
            if (dotPos != -1) {
                return elements.getPackageElement(fqn.substring(0, dotPos));
            }
        }
        return null;
    }

    /**
     * Returns true if the element is a static element: whether it is a static field, static method,
     * or static class.
     *
     * @return true if element is static
     */
    public static boolean isStatic(Element element) {
        return element.getModifiers().contains(Modifier.STATIC);
    }

    /**
     * Returns true if the element is a final element: a final field, final method, or final class.
     *
     * @return true if the element is final
     */
    public static boolean isFinal(Element element) {
        return element.getModifiers().contains(Modifier.FINAL);
    }

    /**
     * Returns true if the element is an effectively final element.
     *
     * @return true if the element is effectively final
     */
    public static boolean isEffectivelyFinal(Element element) {
        Symbol sym = (Symbol) element;
        if (sym.getEnclosingElement().getKind() == ElementKind.METHOD
                && (sym.getEnclosingElement().flags() & (Flags.ABSTRACT | Flags.NATIVE)) != 0) {
            return true;
        }
        return (sym.flags() & (Flags.FINAL | Flags.EFFECTIVELY_FINAL)) != 0;
    }

    /**
     * Returns the {@code TypeMirror} for usage of Element as a value. It returns the return type of
     * a method element, the class type of a constructor, or simply the type mirror of the element
     * itself.
     *
     * @param element the element whose type to obtain
     * @return the type for the element used as a value
     */
    @SuppressWarnings("nullness:dereference.of.nullable") // a constructor has an enclosing class
    public static TypeMirror getType(Element element) {
        if (element.getKind() == ElementKind.METHOD) {
            return ((ExecutableElement) element).getReturnType();
        } else if (element.getKind() == ElementKind.CONSTRUCTOR) {
            return enclosingTypeElement(element).asType();
        } else {
            return element.asType();
        }
    }

    /**
     * Returns the qualified name of the innermost class enclosing the provided {@code Element}.
     *
     * @param element an element enclosed by a class, or a {@code TypeElement}
     * @return the qualified {@code Name} of the innermost class enclosing the element
     */
    public static @Nullable Name getQualifiedClassName(Element element) {
        if (element.getKind() == ElementKind.PACKAGE) {
            PackageElement elem = (PackageElement) element;
            return elem.getQualifiedName();
        }

        TypeElement elem = enclosingTypeElement(element);
        if (elem == null) {
            return null;
        }

        return elem.getQualifiedName();
    }

    /**
     * Returns a verbose name that identifies the element.
     *
     * @param elt the element whose name to obtain
     * @return the qualified name of the given element
     */
    @SuppressWarnings("signature:assignment.type.incompatible") // TODO ensure assignments
    public static @CanonicalName @Interned String getQualifiedName(Element elt) {
        @CanonicalName @Interned String s = qualifiedNameCache.get(elt);
        if (s == null) {
            if (elt instanceof QualifiedNameable) {
                s = ((QualifiedNameable) elt).getQualifiedName().toString().intern();
            } else {
                s = (getQualifiedName(elt.getEnclosingElement()) + "." + elt).intern();
            }
            qualifiedNameCache.put(elt, s);
        }
        return s;
    }

    /**
     * Returns the binary name of the given type.
     *
     * @param te a type
     * @return the binary name of the type
     */
    @SuppressWarnings("signature:return.type.incompatible") // string manipulation
    public static @BinaryName String getBinaryName(TypeElement te) {
        Element enclosing = te.getEnclosingElement();
        String simpleName = te.getSimpleName().toString();
        if (enclosing == null) { // is this possible?
            return simpleName;
        }
        if (ElementUtils.isTypeElement(enclosing)) {
            return getBinaryName((TypeElement) enclosing) + "$" + simpleName;
        } else if (enclosing.getKind() == ElementKind.PACKAGE) {
            PackageElement pe = (PackageElement) enclosing;
            if (pe.isUnnamed()) {
                return simpleName;
            } else {
                return pe.getQualifiedName() + "." + simpleName;
            }
        } else {
            // This case occurs for anonymous inner classes. Fall back to the flatname method.
            return ((ClassSymbol) te).flatName().toString();
        }
    }

    /**
     * Returns the canonical representation of the method declaration, which contains simple names
     * of the types only.
     *
     * @param element a method declaration
     * @return the simple name of the method, followed by the simple names of the formal parameter
     *     types
     */
    public static String getSimpleSignature(ExecutableElement element) {
        // note: constructor simple name is <init>
        StringJoiner sj = new StringJoiner(",", element.getSimpleName() + "(", ")");
        for (Iterator<? extends VariableElement> i = element.getParameters().iterator();
                i.hasNext(); ) {
            sj.add(TypesUtils.simpleTypeName(i.next().asType()));
        }
        return sj.toString();
    }

    /**
     * Returns a user-friendly name for the given method, which includes the name of the enclosing
     * type. Does not return {@code "<init>"} or {@code "<clinit>"} as
     * ExecutableElement.getSimpleName() does. For a member of an anonymous class, which has no
     * name, the enclosing type is described as {@code "anonymous "} followed by the simple name of
     * its supertype.
     *
     * @param element a method declaration
     * @return a user-friendly name for the method
     */
    public static CharSequence getSimpleDescription(ExecutableElement element) {
        TypeElement enclosingType = (TypeElement) element.getEnclosingElement();
        String enclosingTypeName = enclosingType.getSimpleName().toString();
        if (enclosingTypeName.isEmpty()) {
            List<? extends TypeMirror> interfaces = enclosingType.getInterfaces();
            TypeMirror supertype =
                    interfaces.isEmpty() ? enclosingType.getSuperclass() : interfaces.get(0);
            enclosingTypeName =
                    "anonymous "
                            + (supertype.getKind() == TypeKind.DECLARED
                                    ? ((DeclaredType) supertype).asElement().getSimpleName()
                                    : supertype);
        }
        Name methodName = element.getSimpleName();
        switch (methodName.toString()) {
            case "<init>":
                return enclosingTypeName + " constructor";
            case "<clinit>":
                return "class initializer for " + enclosingTypeName;
            default:
                return enclosingTypeName + "." + methodName;
        }
    }

    /**
     * Check if the element is an element for 'java.lang.Object'
     *
     * @param element the type element
     * @return true iff the element is java.lang.Object element
     */
    public static boolean isObject(TypeElement element) {
        return InternalUtils.isJavaLangObjectName(element.getQualifiedName());
    }

    /**
     * Check if the element is an element for 'java.lang.String'
     *
     * @param element the type element
     * @return true iff the element is java.lang.String element
     */
    public static boolean isString(TypeElement element) {
        return InternalUtils.sameName(element.getQualifiedName(), "java.lang.String");
    }

    /**
     * Returns true if the element is a reference to a compile-time constant.
     *
     * @param elt an element
     * @return true if the element is a reference to a compile-time constant
     */
    public static boolean isCompileTimeConstant(@Nullable Element elt) {
        return elt != null
                && (elt.getKind() == ElementKind.FIELD
                        || elt.getKind() == ElementKind.LOCAL_VARIABLE)
                && ((VariableElement) elt).getConstantValue() != null;
    }

    /**
     * Returns true if a given element came from a source file.
     *
     * <p>By contrast, {@link ElementUtils#isElementFromByteCode(Element)} returns true if there is
     * a classfile for the given element, even if there is also a source file.
     *
     * <p>An element with no enclosing type element is not from a source file that is being
     * compiled, so this returns false for it: a package, or the type variable of a captured
     * wildcard, which javac synthesizes and which no source file declares.
     *
     * @param element the element to check, or null
     * @return true if a source file containing the element is being compiled
     */
    public static boolean isElementFromSourceCode(@Nullable Element element) {
        if (element == null) {
            return false;
        }
        TypeElement enclosingTypeElement = enclosingTypeElement(element);
        if (enclosingTypeElement == null) {
            return false;
        }
        return isElementFromSourceCodeImpl((Symbol.ClassSymbol) enclosingTypeElement);
    }

    /**
     * Returns true if a given ClassSymbol came from a source file.
     *
     * <p>By contrast, {@link ElementUtils#isElementFromByteCode(Element)} returns true if there is
     * a classfile for the given element, even if there is also a source file.
     *
     * @param symbol the class to check
     * @return true if a source file containing the class is being compiled
     */
    private static boolean isElementFromSourceCodeImpl(Symbol.ClassSymbol symbol) {
        // This is a bit of a hack to avoid treating JDK as source files. JDK files' toUri() method
        // returns just the name of the file (e.g. "Object.java"), but any file actually being
        // compiled returns a file URI to the source file.
        JavaFileObject sourcefile = symbol.sourcefile;
        if (sourcefile == null) {
            return false;
        }
        Boolean cached = isCompiledSourceFileCache.get(sourcefile);
        if (cached != null) {
            return cached;
        }
        boolean result =
                sourcefile.getKind() == JavaFileObject.Kind.SOURCE
                        && sourcefile.toUri().toString().startsWith("file:");
        isCompiledSourceFileCache.put(sourcefile, result);
        return result;
    }

    /**
     * Returns true if the element is declared in ByteCode. Always return false if elt is a package.
     *
     * @param elt some element
     * @return true if the element is declared in ByteCode
     * @deprecated Use {@code !isElementFromSourceCode(elt)} to check if an element is not being
     *     compiled from source. If you also need to account for stub files, use {@link
     *     org.checkerframework.framework.type.AnnotatedTypeFactory#isFromByteCode(Element)}. This
     *     method is deprecated because its semantics are rarely what is desired: it returns true if
     *     a classfile exists for the given element, even if it is also being compiled from source.
     */
    @Deprecated // 2026-07-15
    public static boolean isElementFromByteCode(@Nullable Element elt) {
        if (elt == null) {
            return false;
        }

        if (elt instanceof Symbol.ClassSymbol) {
            Symbol.ClassSymbol clss = (Symbol.ClassSymbol) elt;
            if (null != clss.classfile) {
                // The class file could be a .java file
                return clss.classfile.getKind() == JavaFileObject.Kind.CLASS;
            } else {
                return elt.asType().getKind().isPrimitive();
            }
        }
        return isElementFromByteCode(elt.getEnclosingElement());
    }

    /**
     * Returns the path to the source file containing {@code element}, which must be from source
     * code.
     *
     * @param element the type element to look at
     * @return path to the source file containing {@code element}
     */
    public static String getSourceFilePath(TypeElement element) {
        String path = ((ClassSymbol) element).sourcefile.toUri().getPath();
        if (path == null) {
            throw new BugInCF("Unexpected null path for TypeElement: " + element);
        }
        return path;
    }

    /**
     * Returns the field of the class or {@code null} if not found.
     *
     * @param type the TypeElement to search
     * @param name name of a field
     * @return the VariableElement for the field if it was found, null otherwise
     */
    public static @Nullable VariableElement findFieldInType(TypeElement type, String name) {
        for (VariableElement field : ElementFilter.fieldsIn(type.getEnclosedElements())) {
            if (InternalUtils.sameName(field.getSimpleName(), name)) {
                return field;
            }
        }
        return null;
    }

    /**
     * Returns the elements of the fields whose simple names are in {@code names} and are declared
     * in {@code type}.
     *
     * <p>If a field isn't declared in {@code type}, its element isn't included in the returned set.
     * If none of the fields is declared in {@code type}, the empty set is returned.
     *
     * @param type where to look for fields
     * @param names simple names of fields that might be declared in {@code type}
     * @return the elements of the fields whose simple names are {@code names} and are declared in
     *     {@code type}
     */
    public static Set<VariableElement> findFieldsInType(
            TypeElement type, Collection<String> names) {
        Set<VariableElement> results = ArraySet.newArraySetOrHashSet(names.size());
        for (VariableElement field : ElementFilter.fieldsIn(type.getEnclosedElements())) {
            if (names.contains(field.getSimpleName().toString())) {
                results.add(field);
            }
        }
        return results;
    }

    /**
     * Returns non-private field elements, and side-effects {@code names} to remove them. For every
     * field name in {@code names} that is declared in {@code type} or a supertype, add its element
     * to the returned set and remove it from {@code names}.
     *
     * <p>When this routine returns, the combination of the return value and {@code names} has the
     * same cardinality, and represents the same fields, as {@code names} did when the method was
     * called.
     *
     * @param type where to look for fields
     * @param names simple names of fields that might be declared in {@code type} or a supertype.
     *     Names that are found are removed from this list.
     * @return the {@code VariableElement}s for non-private fields that are declared in {@code type}
     *     whose simple names were in {@code names} when the method was called
     */
    public static Set<VariableElement> findFieldsInTypeOrSuperType(
            TypeMirror type, Collection<String> names) {
        int origCardinality = names.size();
        Set<VariableElement> elements = ArraySet.newArraySetOrHashSet(origCardinality);
        findFieldsInTypeOrSuperType(type, names, elements);
        // Since `names` may contain duplicates, I don't trust the claim in the documentation about
        // cardinality.  (Does any code depend on the invariant, though?)
        if (origCardinality != names.size() + elements.size()) {
            throw new BugInCF(
                    "Bad sizes: %d != %d + %d ; names=%s  elements=%s",
                    origCardinality, names.size(), elements.size(), names, elements);
        }
        return elements;
    }

    /**
     * Side-effects both {@code foundFields} (which starts empty) and {@code notFound}, conceptually
     * moving elements from {@code notFound} to {@code foundFields}.
     */
    private static void findFieldsInTypeOrSuperType(
            TypeMirror type, Collection<String> notFound, Set<VariableElement> foundFields) {
        if (TypesUtils.isObject(type)) {
            return;
        }
        TypeElement elt = TypesUtils.getTypeElement(type);
        assert elt != null : "@AssumeAssertion(nullness): assumption";
        Set<VariableElement> fieldElts = findFieldsInType(elt, notFound);
        // Use a new list to avoid a ConcurrentModificationException.
        for (VariableElement field : new ArrayList<>(fieldElts)) {
            if (!field.getModifiers().contains(Modifier.PRIVATE)) {
                notFound.remove(field.getSimpleName().toString());
            } else {
                fieldElts.remove(field);
            }
        }
        foundFields.addAll(fieldElts);

        if (!notFound.isEmpty()) {
            findFieldsInTypeOrSuperType(elt.getSuperclass(), notFound, foundFields);
        }
    }

    /**
     * Returns true if {@code element} is "com.sun.tools.javac.comp.Resolve$SymbolNotFoundError".
     *
     * @param element the element to test
     * @return true if {@code element} is "com.sun.tools.javac.comp.Resolve$SymbolNotFoundError"
     * @deprecated This method is unused and will be removed. Its name is misleading: it returns
     *     false for every erroneous element except a {@code SymbolNotFoundError}.
     */
    @Deprecated // 2026-11-12
    public static boolean isError(Element element) {
        // The JVM interns class names, as the annotated JDK's @Interned on Class.getName() records,
        // so == is correct; the Interning Checker reports equals() here as unnecessary.
        return element.getClass().getName()
                == "com.sun.tools.javac.comp.Resolve$SymbolNotFoundError";
    }

    /**
     * Does the given element need a receiver for accesses? For example, an access to a local
     * variable does not require a receiver.
     *
     * @param element the element to test
     * @return true if the element requires a receiver for accesses
     */
    public static boolean hasReceiver(Element element) {
        if (element.getKind() == ElementKind.CONSTRUCTOR) {
            // The enclosing element of a constructor is the class it creates.
            // A constructor can only have a receiver if the class it creates has an outer type.
            TypeMirror t = element.getEnclosingElement().asType();
            return TypesUtils.hasEnclosingType(t);
        } else if (element.getKind() == ElementKind.FIELD) {
            if (ElementUtils.isStatic(element)
                    // Artificial fields in interfaces are not marked as static, so check that
                    // the field is not declared in an interface.
                    || element.getEnclosingElement().getKind().isInterface()) {
                return false;
            } else {
                // In constructors, the element for "this" is a non-static field, but that field
                // does not have a receiver.
                return !InternalUtils.isThisName(element.getSimpleName());
            }
        }
        return element.getKind() == ElementKind.METHOD && !ElementUtils.isStatic(element);
    }

    /**
     * Returns the class in which a simple name of the member class {@code memberClass}, used in the
     * body of {@code scope}, is found, as javac determines it: the innermost class among {@code
     * scope} and its lexically enclosing classes that is the class that declares {@code
     * memberClass} or a subclass of it. Like javac, this also applies to a private member class or
     * one without an access modifier, which a subclass does not inherit: the enclosing instance of
     * such a member class is still that of the innermost such class. For a name in the header of a
     * class, pass the class that encloses it, as the members of a class are not in scope in its
     * header.
     *
     * @param scope the class in whose body the simple name is used
     * @param memberClass a member class
     * @return the class in which a simple name of {@code memberClass} is found, or null if there is
     *     none
     */
    public static @Nullable TypeElement findClassWithMember(
            TypeElement scope, TypeElement memberClass) {
        Element declaring = memberClass.getEnclosingElement();
        for (TypeElement outer = scope; outer != null; outer = strictEnclosingTypeElement(outer)) {
            if (outer.equals(declaring)) {
                return outer;
            }
            for (TypeElement sup = getSuperClass(outer); sup != null; sup = getSuperClass(sup)) {
                if (sup.equals(declaring)) {
                    return outer;
                }
            }
        }
        return null;
    }

    /**
     * Returns a type's superclass, or null if it does not have a superclass (it is object or an
     * interface, or the superclass is not on the classpath).
     *
     * @param typeElt a type element
     * @return the superclass of {@code typeElt}
     */
    public static @Nullable TypeElement getSuperClass(TypeElement typeElt) {
        TypeMirror superTypeMirror;
        try {
            superTypeMirror = typeElt.getSuperclass();
        } catch (com.sun.tools.javac.code.Symbol.CompletionFailure cf) {
            // Looking up a supertype failed. This sometimes happens when transitive dependencies
            // are not on the classpath.  As javac didn't complain, let's also not complain.
            return null;
        }

        if (superTypeMirror == null || superTypeMirror.getKind() == TypeKind.NONE) {
            return null;
        } else {
            return (TypeElement) ((DeclaredType) superTypeMirror).asElement();
        }
    }

    /**
     * Determine all type elements for the supertypes of the given type element. This is the
     * transitive closure of the extends and implements clauses.
     *
     * <p>TODO: can we learn from the implementation of
     * com.sun.tools.javac.model.JavacElements.getAllMembers(TypeElement)?
     *
     * @param type the type whose supertypes to return
     * @param elements the Element utilities
     * @return supertypes of {@code type}
     */
    public static List<TypeElement> getSuperTypes(TypeElement type, Elements elements) {
        if (type == null) {
            return Collections.emptyList();
        }

        List<TypeElement> superElems = new ArrayList<>();

        // Set up a stack containing `type`, which is our starting point.
        Deque<TypeElement> stack = new ArrayDeque<>();
        stack.push(type);

        while (!stack.isEmpty()) {
            TypeElement current = stack.pop();

            // For each direct supertype of the current type element, if it
            // hasn't already been visited, push it onto the stack and
            // add it to our superElems set.
            TypeElement supercls = ElementUtils.getSuperClass(current);
            if (supercls != null) {
                if (!superElems.contains(supercls)) {
                    stack.push(supercls);
                    superElems.add(supercls);
                }
            }

            for (TypeMirror supertypeitf : current.getInterfaces()) {
                TypeElement superitf = (TypeElement) ((DeclaredType) supertypeitf).asElement();
                if (!superElems.contains(superitf)) {
                    stack.push(superitf);
                    superElems.add(superitf);
                }
            }
        }

        // Include java.lang.Object as implicit superclass for all classes and interfaces.
        TypeElement jlobject = elements.getTypeElement("java.lang.Object");
        if (!superElems.contains(jlobject)) {
            superElems.add(jlobject);
        }

        return Collections.unmodifiableList(superElems);
    }

    /**
     * Determine all type elements for the direct supertypes of the given type element. This is the
     * union of the extends and implements clauses.
     *
     * @param type the type whose supertypes to return
     * @param elements the Element utilities
     * @return direct supertypes of {@code type}
     */
    public static List<TypeElement> getDirectSuperTypeElements(
            TypeElement type, Elements elements) {
        TypeMirror superclass = type.getSuperclass();
        List<? extends TypeMirror> interfaces = type.getInterfaces();
        List<TypeElement> result = new ArrayList<TypeElement>(interfaces.size() + 1);
        if (superclass.getKind() != TypeKind.NONE) {
            @SuppressWarnings("nullness:assignment") // Not null because the TypeKind is not NONE.
            @NonNull TypeElement superclassElement = TypesUtils.getTypeElement(superclass);
            result.add(superclassElement);
        }
        for (TypeMirror interfac : interfaces) {
            @SuppressWarnings("nullness:assignment") // every interface is a type
            @NonNull TypeElement interfaceElt = TypesUtils.getTypeElement(interfac);
            result.add(interfaceElt);
        }
        return result;
    }

    /**
     * Returns all fields declared in the given type or any superclass/interface.
     *
     * <p>TODO: should this use javax.lang.model.util.Elements.getAllMembers(TypeElement) instead of
     * our own getSuperTypes?
     *
     * @param type the type whose fields to return
     * @param elements the Element utilities
     * @return fields of {@code type}
     */
    public static List<VariableElement> getAllFieldsIn(TypeElement type, Elements elements) {
        // ElementFilter.fieldsIn returns a new list
        List<VariableElement> fields = ElementFilter.fieldsIn(type.getEnclosedElements());
        List<TypeElement> alltypes = getSuperTypes(type, elements);
        for (TypeElement atype : alltypes) {
            fields.addAll(ElementFilter.fieldsIn(atype.getEnclosedElements()));
        }
        return Collections.unmodifiableList(fields);
    }

    /**
     * Returns all enum constants declared in the given enumeration.
     *
     * @param type an Enum type
     * @return all enum constants declared in the given enumeration
     */
    public static List<VariableElement> getEnumConstants(TypeElement type) {
        List<? extends Element> enclosedElements = type.getEnclosedElements();
        List<VariableElement> enumConstants = new ArrayList<>(enclosedElements.size());
        for (Element e : enclosedElements) {
            if (e.getKind() == ElementKind.ENUM_CONSTANT) {
                enumConstants.add((VariableElement) e);
            }
        }
        return enumConstants;
    }

    /**
     * Returns all methods declared in the given type or any superclass/interface. Note that no
     * constructors will be returned.
     *
     * <p>TODO: should this use javax.lang.model.util.Elements.getAllMembers(TypeElement) instead of
     * our own getSuperTypes?
     *
     * @param type the type whose methods to return
     * @param elements the Element utilities
     * @return methods of {@code type}
     */
    public static List<ExecutableElement> getAllMethodsIn(TypeElement type, Elements elements) {
        // ElementFilter.fieldsIn returns a new list
        List<ExecutableElement> meths = ElementFilter.methodsIn(type.getEnclosedElements());

        List<TypeElement> alltypes = getSuperTypes(type, elements);
        for (TypeElement atype : alltypes) {
            meths.addAll(ElementFilter.methodsIn(atype.getEnclosedElements()));
        }
        return Collections.unmodifiableList(meths);
    }

    /**
     * Returns all nested/inner classes/interfaces declared in the given type.
     *
     * @param type a type
     * @return all nested/inner classes/interfaces declared in {@code type}
     */
    public static List<TypeElement> getAllTypeElementsIn(TypeElement type) {
        return ElementFilter.typesIn(type.getEnclosedElements());
    }

    /** The set of kinds that represent types. */
    private static final Set<ElementKind> typeElementKinds;

    static {
        typeElementKinds = EnumSet.noneOf(ElementKind.class);
        for (ElementKind kind : ElementKind.values()) {
            if (kind.isClass() || kind.isInterface()) {
                typeElementKinds.add(kind);
            }
        }
    }

    /**
     * Returns the set of kinds that represent classes.
     *
     * @return the set of kinds that represent classes
     */
    public static Set<ElementKind> typeElementKinds() {
        return typeElementKinds;
    }

    /**
     * Is the given element kind a type, i.e., a class, enum, interface, or annotation type.
     *
     * @param element the element to test
     * @return true, iff the given kind is a class kind
     */
    public static boolean isTypeElement(Element element) {
        return typeElementKinds().contains(element.getKind());
    }

    /**
     * Return true if the element is an anonymous class.
     *
     * @param element the element to test
     * @return true if the element is an anonymous class
     * @see #isAnonymousConstructor(Element)
     * @see TreeUtils#isAnonymousClass(ClassTree)
     * @see TypesUtils#isAnonymous(TypeMirror)
     */
    public static boolean isAnonymous(Element element) {
        return element instanceof TypeElement
                && ((TypeElement) element).getNestingKind() == NestingKind.ANONYMOUS;
    }

    /**
     * Returns the type that an anonymous class is created from: the interface it implements if it
     * implements one, and otherwise its superclass.
     *
     * <p>An anonymous class names exactly one supertype -- {@code new Iface() {}} or {@code new
     * AClass() {}} -- so it implements at most one interface, and {@code getInterfaces()} being
     * non-empty is what distinguishes the two cases.
     *
     * <p>The result is null only if that supertype is not a declared type, which means it did not
     * resolve: an anonymous class names exactly one supertype, and {@code getSuperclass()} is a
     * {@code NoType} only for {@code java.lang.Object} and for interfaces, neither of which an
     * anonymous class can be. Source that fails to resolve does not reach a checker -- {@link
     * javax.annotation.processing.Processor} runs after attribution and {@code
     * SourceChecker.typeProcess} returns early once javac has reported an error -- so a caller
     * should treat null as an unresolvable supertype read from bytecode (an incomplete classpath)
     * and skip, rather than report it as a bug in the checker.
     *
     * @param anonClass an anonymous class
     * @return the declared type {@code anonClass} is created from, or null if that supertype did
     *     not resolve
     * @see #isAnonymous(Element)
     */
    public static @Nullable DeclaredType getAnonymousSupertype(TypeElement anonClass) {
        List<? extends TypeMirror> interfaces = anonClass.getInterfaces();
        TypeMirror superType = interfaces.isEmpty() ? anonClass.getSuperclass() : interfaces.get(0);
        return superType.getKind() == TypeKind.DECLARED ? (DeclaredType) superType : null;
    }

    /**
     * Return true if the element is a constructor of an anonymous class.
     *
     * @param element the element to test
     * @return true if the element is a constructor of an anonymous class
     * @see #isAnonymous(Element)
     * @see TreeUtils#isAnonymousConstructor(MethodTree)
     * @see TreeUtils#isAnonymousConstructorWithExplicitEnclosingExpression(ExecutableElement,
     *     NewClassTree)
     */
    public static boolean isAnonymousConstructor(Element element) {
        return element.getKind() == ElementKind.CONSTRUCTOR
                && isAnonymous(element.getEnclosingElement());
    }

    /**
     * Return true if the element is a type declaration.
     *
     * @param elt the element to test
     * @return true if the argument is a type declaration
     */
    public static boolean isTypeDeclaration(Element elt) {
        return isTypeElement(elt) || elt.getKind() == ElementKind.TYPE_PARAMETER;
    }

    /** The set of kinds that represent local variables. */
    private static final Set<ElementKind> localVariableElementKinds =
            EnumSet.of(
                    ElementKind.LOCAL_VARIABLE,
                    ElementKind.RESOURCE_VARIABLE,
                    ElementKind.EXCEPTION_PARAMETER);

    /**
     * Returns true if the element is a local variable.
     *
     * @param elt the element to test
     * @return true if the argument is a local variable
     */
    public static boolean isLocalVariable(Element elt) {
        return localVariableElementKinds.contains(elt.getKind());
    }

    /**
     * Returns true if the element is a binding variable.
     *
     * <p>This implementation compiles and runs under JDK 8 and 11 as well as versions that contain
     * {@code ElementKind.BINDING_VARIABLE}.
     *
     * @param element the element to test
     * @return true if the element is a binding variable
     */
    public static boolean isBindingVariable(Element element) {
        return element.getKind() == BINDING_VARIABLE_KIND;
    }

    /**
     * {@code ElementKind.BINDING_VARIABLE} on JDK 16 or later, otherwise null. JDK 14 and 15 have
     * the constant for a preview feature, which {@link #isBindingVariable} does not recognize.
     */
    private static final @Nullable ElementKind BINDING_VARIABLE_KIND =
            SystemUtil.jreVersion >= 16 ? elementKind("BINDING_VARIABLE") : null;

    /**
     * {@code ElementKind.RECORD}, or null on a JDK whose {@code ElementKind} has no such constant.
     */
    private static final @Nullable ElementKind RECORD_KIND = elementKind("RECORD");

    /**
     * Returns the {@code ElementKind} constant with the given name, or null on a JDK whose {@code
     * ElementKind} has no such constant. Constants added after JDK 8 cannot be named directly,
     * since the code is compiled for JDK 8.
     *
     * @param name the name of the constant
     * @return the constant, or null if it does not exist
     */
    private static @Nullable ElementKind elementKind(String name) {
        try {
            return ElementKind.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Returns true if the element is a record accessor method.
     *
     * @param methodElement a method element
     * @return true if the element is a record accessor method
     */
    public static boolean isRecordAccessor(ExecutableElement methodElement) {
        // Can only be a record accessor if it has no parameters.
        if (!methodElement.getParameters().isEmpty()) {
            return false;
        }

        TypeElement enclosing = (TypeElement) methodElement.getEnclosingElement();
        if (isRecordElement(enclosing)) {
            String methodName = methodElement.getSimpleName().toString();
            List<? extends Element> encloseds = enclosing.getEnclosedElements();
            for (Element enclosed : encloseds) {
                if (isRecordComponentElement(enclosed)
                        && InternalUtils.sameName(enclosed.getSimpleName(), methodName)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Returns the accessor method of a record component.
     *
     * @param recordElt a record
     * @param componentName the name of a component of {@code recordElt}
     * @return the accessor of the component, or null if there is none
     */
    public static @Nullable ExecutableElement getRecordAccessor(
            TypeElement recordElt, Name componentName) {
        for (ExecutableElement method : ElementFilter.methodsIn(recordElt.getEnclosedElements())) {
            if (method.getParameters().isEmpty() && method.getSimpleName() == componentName) {
                return method;
            }
        }
        return null;
    }

    /**
     * Returns true if the given {@link Element} is part of a record that has been automatically
     * generated by the compiler. This can be a field that is derived from the record's header field
     * list, or an automatically generated canonical constructor.
     *
     * @param e the {@link Element} for a member of a record
     * @return true if the given element is generated by the compiler
     */
    public static boolean isAutoGeneratedRecordMember(Element e) {
        if (!(e instanceof Symbol)) {
            return false;
        }
        // Generated constructors seem to get GENERATEDCONSTR even though the documentation
        // seems to imply they would get GENERATED_MEMBER like the fields do.
        return (((Symbol) e).flags() & (Flags_GENERATED_MEMBER | Flags.GENERATEDCONSTR)) != 0;
    }

    /**
     * Check that a method Element matches a signature.
     *
     * <p>Note: Matching the receiver type must be done elsewhere as the Element receiver type is
     * only populated when annotated.
     *
     * @param method the method Element to be tested
     * @param methodName the goal method name
     * @param parameters the goal formal parameter Classes
     * @return true if the method matches the methodName and parameters
     */
    public static boolean matchesElement(
            ExecutableElement method, String methodName, Class<?>... parameters) {
        if (!InternalUtils.sameName(method.getSimpleName(), methodName)) {
            return false;
        }

        List<? extends VariableElement> params = method.getParameters();
        if (params.size() != parameters.length) {
            return false;
        }
        for (int i = 0, n = params.size(); i < n; ++i) {
            // Class.getName() returns the JVM binary form ("[Ljava.lang.String;" for arrays,
            // "java.util.Map$Entry" for nested classes), which does not match the source-form
            // string produced by TypeMirror.toString().  getCanonicalName() uses the source form.
            String goalName = parameters[i].getCanonicalName();
            if (goalName == null) {
                // Local/anonymous classes have no canonical name; TypeMirror.toString() uses the
                // simple name.
                goalName = parameters[i].getSimpleName();
            }
            // Class.getCanonicalName() returns the source-form name that TypeMirror.toString()
            // also produces; string-level matching is intentional here.
            @SuppressWarnings("TypeToString")
            boolean typeMismatch = !params.get(i).asType().toString().equals(goalName);
            if (typeMismatch) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns true if the given element is, or overrides, {@code method}.
     *
     * @param questioned an element that might override {@code method}
     * @param method a method that might be overridden
     * @param env the processing environment
     * @return true if {@code questioned} is, or overrides, {@code method}
     */
    public static boolean isMethod(
            ExecutableElement questioned, ExecutableElement method, ProcessingEnvironment env) {
        return questioned.equals(method)
                || env.getElementUtils()
                        .overrides(
                                questioned, method, (TypeElement) questioned.getEnclosingElement());
    }

    /**
     * Given an annotation name, return true if the element has the annotation of that name.
     *
     * <p>It is more efficient to use {@code Element#getAnnotation(Class)}, but note that both
     * methods ignore types from annotation files, such as stub or ajava files.
     *
     * <p>To include types from annotation files, use {@code AnnotatedTypeFactory#fromElement} or
     * {@code AnnotatedTypeFactory#getDeclAnnotations}.
     *
     * @param element the element
     * @param annotName name of the annotation
     * @return true if the element has the annotation of that name
     */
    public static boolean hasAnnotation(Element element, String annotName) {
        for (AnnotationMirror anm : element.getAnnotationMirrors()) {
            if (AnnotationUtils.areSameByName(anm, annotName)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the TypeElement for the given class.
     *
     * @param processingEnv the processing environment
     * @param clazz a class
     * @return the TypeElement for the class
     */
    public static TypeElement getTypeElement(ProcessingEnvironment processingEnv, Class<?> clazz) {
        @CanonicalName String className = clazz.getCanonicalName();
        if (className == null) {
            throw new BugInCF("Anonymous class " + clazz + " has no canonical name");
        }
        return processingEnv.getElementUtils().getTypeElement(className);
    }

    /**
     * Returns all the supertypes of a given type, including the type itself. The result includes
     * both superclasses and implemented interfaces.
     *
     * @param type a type
     * @param env the processing environment
     * @return list including the type and all its supertypes, with a guarantee that direct
     *     supertypes (i.e. those that appear in extends or implements clauses) appear before
     *     indirect supertypes
     */
    public static List<TypeElement> getAllSupertypes(TypeElement type, ProcessingEnvironment env) {
        Context ctx = ((JavacProcessingEnvironment) env).getContext();
        com.sun.tools.javac.code.Types javacTypes = com.sun.tools.javac.code.Types.instance(ctx);
        return CollectionsPlume.<Type, TypeElement>mapList(
                t -> (TypeElement) t.tsym, javacTypes.closure(((Symbol) type).type));
    }

    /**
     * Returns the methods that are overridden or implemented by a given method.
     *
     * @param m a method
     * @param types the type utilities
     * @return the methods that {@code m} overrides or implements
     */
    public static Set<? extends ExecutableElement> getOverriddenMethods(
            ExecutableElement m, Types types) {
        JavacTypes t = (JavacTypes) types;
        return t.getOverriddenMethods(m);
    }

    /**
     * Returns true if the two elements are in the same class. The two elements should be class
     * members, such as methods or fields.
     *
     * @param e1 an element
     * @param e2 an element
     * @return true if the two elements are in the same class
     * @deprecated This method is unused and will be removed.
     */
    @Deprecated // 2026-11-12
    public static boolean inSameClass(Element e1, Element e2) {
        return e1.getEnclosingElement().equals(e2.getEnclosingElement());
    }

    /**
     * Returns true if {@code member} is a member of {@code type}: {@code type} declares it, or
     * inherits it from a supertype (JLS 8.2, 8.3, 8.4.8, 8.5, 9.2).
     *
     * <ul>
     *   <li>Constructors and initializers are not members.
     *   <li>A private member is not inherited.
     *   <li>A member with package access is inherited only through classes in its package.
     *   <li>A static method of an interface is not inherited.
     *   <li>A field or member class is not inherited through a class that declares a field or
     *       member class of the same name, which hides it.
     *   <li>An interface has a member for each public instance method of {@code Object}.
     * </ul>
     *
     * <p>A method is assumed not to be overridden or hidden on the way to {@code type}; this holds
     * for the method that javac resolves for a use of a method name in {@code type}.
     *
     * @param member a field, method, or member class
     * @param type a class or interface
     * @return true if {@code member} is declared in or inherited by {@code type}
     */
    public static boolean isMemberOf(Element member, TypeElement type) {
        ElementKind kind = member.getKind();
        if (kind == ElementKind.CONSTRUCTOR
                || kind == ElementKind.STATIC_INIT
                || kind == ElementKind.INSTANCE_INIT) {
            return false;
        }
        TypeElement declaringType = strictEnclosingTypeElement(member);
        if (declaringType == null) {
            return false;
        }
        if (type.equals(declaringType)) {
            return true;
        }
        Set<Modifier> modifiers = member.getModifiers();
        if (modifiers.contains(Modifier.PRIVATE)) {
            return false;
        }
        boolean declaredInInterface = declaringType.getKind().isInterface();
        if (declaredInInterface
                && kind == ElementKind.METHOD
                && modifiers.contains(Modifier.STATIC)) {
            return false;
        }
        if (type.getKind().isInterface() && isObject(declaringType)) {
            return kind == ElementKind.METHOD
                    && modifiers.contains(Modifier.PUBLIC)
                    && !modifiers.contains(Modifier.STATIC);
        }
        boolean packageAccess =
                !modifiers.contains(Modifier.PUBLIC)
                        && !modifiers.contains(Modifier.PROTECTED)
                        && !declaredInInterface;
        return inheritsFrom(
                type,
                declaringType,
                member,
                packageAccess ? enclosingPackage(declaringType) : null);
    }

    /**
     * Returns true if {@code type} is {@code supertype}, or inherits {@code member} from it: it is
     * a subtype of {@code supertype} through classes and interfaces that are all in {@code pkg}, if
     * it is non-null, and none of which, other than {@code supertype}, hides {@code member}.
     *
     * @param type a class or interface
     * @param supertype the class or interface that declares {@code member}
     * @param member a field, method, or member class of {@code supertype}
     * @param pkg the package that every type between {@code type} and {@code supertype} must be in,
     *     or null
     * @return true if {@code type} is {@code supertype} or inherits {@code member} from it
     */
    private static boolean inheritsFrom(
            TypeElement type, TypeElement supertype, Element member, @Nullable PackageElement pkg) {
        if (type.equals(supertype)) {
            return true;
        }
        if (pkg != null && !enclosingPackage(type).equals(pkg)) {
            return false;
        }
        if (hides(type, member)) {
            return false;
        }
        if (inheritsFromDirectSupertype(type.getSuperclass(), supertype, member, pkg)) {
            return true;
        }
        for (TypeMirror directSupertype : type.getInterfaces()) {
            if (inheritsFromDirectSupertype(directSupertype, supertype, member, pkg)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns true if {@code directSupertype} is a declared type whose element {@link #inheritsFrom
     * inherits} {@code member} from {@code supertype}.
     *
     * @param directSupertype a direct supertype of a class or interface; may be of kind {@code
     *     NONE}
     * @param supertype the class or interface that declares {@code member}
     * @param member a field, method, or member class of {@code supertype}
     * @param pkg the package that every type between {@code directSupertype} and {@code supertype}
     *     must be in, or null
     * @return true if {@code directSupertype} inherits {@code member} from {@code supertype}
     */
    private static boolean inheritsFromDirectSupertype(
            TypeMirror directSupertype,
            TypeElement supertype,
            Element member,
            @Nullable PackageElement pkg) {
        return directSupertype.getKind() == TypeKind.DECLARED
                && inheritsFrom(
                        (TypeElement) ((DeclaredType) directSupertype).asElement(),
                        supertype,
                        member,
                        pkg);
    }

    /**
     * Returns true if {@code type} declares a field or member class of the same name as {@code
     * member}, which is a field or member class, respectively.
     *
     * @param type a class or interface
     * @param member a field, method, or member class of a supertype of {@code type}
     * @return true if {@code type} hides {@code member}
     */
    private static boolean hides(TypeElement type, Element member) {
        boolean isField = member.getKind().isField();
        if (!isField && !(member instanceof TypeElement)) {
            return false;
        }
        for (Element enclosed : getEnclosedElementsByName(type, member.getSimpleName())) {
            if (isField ? enclosed.getKind().isField() : enclosed instanceof TypeElement) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the elements of {@code type.getEnclosedElements()} that have the given name, except
     * record components, in the same order. This is faster than a search in {@code
     * type.getEnclosedElements()}, which creates a list of all the enclosed elements.
     *
     * <p>This method does not read the class file of a member class. So the result also contains a
     * member class whose class file is missing, which {@code getEnclosedElements()} omits.
     *
     * @param type a class or interface
     * @param name the simple name of a member
     * @return the fields, methods, constructors, and member types with name {@code name} that are
     *     directly declared by {@code type}
     */
    public static List<Element> getEnclosedElementsByName(TypeElement type, Name name) {
        List<Element> result = new ArrayList<>(2);
        for (Symbol symbol :
                ((ClassSymbol) type)
                        .members()
                        .getSymbolsByName((com.sun.tools.javac.util.Name) name)) {
            // As in TypeSymbol#getEnclosedElements, but read flags_field rather than flags(), which
            // completes the symbol and throws an exception if that fails.
            if ((symbol.flags_field & Flags.SYNTHETIC) == 0 && symbol.owner.equals(type)) {
                result.add(symbol);
            }
        }
        // The scope returns the most recently declared member first.
        Collections.reverse(result);
        return result;
    }

    /**
     * Determine whether the given element is of Kind RECORD, in a way that works on all versions of
     * Java.
     *
     * @param elt the element to test
     * @return whether the element is of the kind RECORD
     */
    public static boolean isRecordElement(Element elt) {
        return elt.getKind() == RECORD_KIND;
    }

    /**
     * Determine whether the given element is of Kind RECORD_COMPONENT, in a way that works on all
     * versions of Java.
     *
     * @param elt the element to test
     * @return whether the element is of the kind RECORD_COMPONENT
     */
    public static boolean isRecordComponentElement(Element elt) {
        ElementKind kind = elt.getKind();
        return kind.name().equals("RECORD_COMPONENT");
    }

    /**
     * Calls getKind() on the given Element, but returns CLASS if the ElementKind is RECORD. This is
     * needed because the Checker Framework runs on JDKs before the RECORD item was added, so RECORD
     * can't be used in case statements, and usually we want to treat them the same as classes.
     *
     * @param elt the element to get the kind for
     * @return the kind of the element, but CLASS if the kind was RECORD
     */
    public static ElementKind getKindRecordAsClass(Element elt) {
        if (isRecordElement(elt)) {
            return ElementKind.CLASS;
        }
        return elt.getKind();
    }

    /** The {@code TypeElement.getRecordComponents()} method. */
    private static final @Nullable Method TYPEELEMENT_GETRECORDCOMPONENTS;

    static {
        if (SystemUtil.jreVersion >= 16) {
            try {
                TYPEELEMENT_GETRECORDCOMPONENTS =
                        TypeElement.class.getMethod("getRecordComponents");
            } catch (NoSuchMethodException e) {
                throw new BugInCF("Cannot access TypeElement.getRecordComponents()", e);
            }
        } else {
            TYPEELEMENT_GETRECORDCOMPONENTS = null;
        }
    }

    /**
     * Calls getRecordComponents on the given TypeElement. Uses reflection because this method is
     * not available before JDK 16. On earlier JDKs, which don't support records anyway, an
     * exception is thrown.
     *
     * @param element the type element to call getRecordComponents on
     * @return the return value of calling getRecordComponents, or empty list if the method is not
     *     available
     */
    @SuppressWarnings({"unchecked", "nullness"}) // because of cast from reflection
    public static List<? extends Element> getRecordComponents(TypeElement element) {
        try {
            return (@NonNull List<? extends Element>)
                    TYPEELEMENT_GETRECORDCOMPONENTS.invoke(element);
        } catch (IllegalAccessException | IllegalArgumentException | InvocationTargetException e) {
            throw new BugInCF("Cannot call TypeElement.getRecordComponents()", e);
        }
    }

    /** The {@code Elements.getModuleElement(CharSequence)} method. */
    private static final @Nullable Method ELEMENTS_GETMODULEELEMENT;

    static {
        if (SystemUtil.jreVersion >= 9) {
            try {
                ELEMENTS_GETMODULEELEMENT =
                        Elements.class.getMethod("getModuleElement", CharSequence.class);
            } catch (NoSuchMethodException e) {
                throw new BugInCF("Cannot access Elements.getModuleElement(CharSequence)", e);
            }
        } else {
            ELEMENTS_GETMODULEELEMENT = null;
        }
    }

    /**
     * Calls {@code getModuleElement(name)} on the given {@code Elements}. Uses reflection because
     * this method is not available before JDK 9 (the module system's introduction). On earlier
     * JDKs, which don't support modules anyway, returns {@code null}.
     *
     * @param elements the {@code Elements} instance to call {@code getModuleElement} on
     * @param name the fully-qualified module name
     * @return the module element for the given name, or {@code null} if not found or if {@code
     *     getModuleElement} is not available on this JDK
     */
    public static @Nullable Element getModuleElement(Elements elements, CharSequence name) {
        if (ELEMENTS_GETMODULEELEMENT == null) {
            return null;
        }
        try {
            return (@Nullable Element) ELEMENTS_GETMODULEELEMENT.invoke(elements, name);
        } catch (IllegalAccessException | IllegalArgumentException | InvocationTargetException e) {
            throw new BugInCF("Cannot call Elements.getModuleElement(CharSequence)", e);
        }
    }

    /**
     * Check if the given element is a compact canonical record constructor.
     *
     * @param elt the element to check
     * @return true if the element is a compact canonical constructor of a record
     */
    public static boolean isCompactCanonicalRecordConstructor(Element elt) {
        return elt.getKind() == ElementKind.CONSTRUCTOR
                && (((Symbol) elt).flags() & Flags_COMPACT_RECORD_CONSTRUCTOR) != 0;
    }

    /**
     * Returns true iff the given element is a resource variable.
     *
     * @param elt an element; may be null, in which case this method always returns false
     * @return true iff the given element represents a resource variable
     */
    public static boolean isResourceVariable(@Nullable Element elt) {
        return elt != null && elt.getKind() == ElementKind.RESOURCE_VARIABLE;
    }

    /**
     * Returns true if the given element is a getter method. A getter method is an instance method
     * with no formal parameters, whose name starts with "get", "is", "not", or "has" followed by an
     * upper-case letter.
     *
     * @param methodElt a method
     * @return true if the given element is a getter method
     */
    public static boolean isGetter(@Nullable ExecutableElement methodElt) {
        if (methodElt == null) {
            return false;
        }
        if (isStatic(methodElt)) {
            return false;
        }
        if (!methodElt.getParameters().isEmpty()) {
            return false;
        }

        // I could check that the method has a non-void return type,
        // and that methods with prefix "is", "has", and "not" return boolean.

        // Constructors and initializers don't have a name starting with a character.
        String name = methodElt.getSimpleName().toString();
        // I expect this code is more efficient than use of a regular expression.
        boolean nameOk =
                nameStartsWith(name, "get")
                        || nameStartsWith(name, "is")
                        || nameStartsWith(name, "not")
                        || nameStartsWith(name, "has");

        if (!nameOk) {
            return false;
        }

        return true;
    }

    /**
     * Returns true if the name starts with the given prefix, followed by an upper-case letter.
     *
     * @param name a name
     * @param prefix a prefix
     * @return true if the name starts with the given prefix, followed by an upper-case letter
     */
    private static boolean nameStartsWith(String name, String prefix) {
        return name.startsWith(prefix)
                && name.length() > prefix.length()
                && Character.isUpperCase(name.charAt(prefix.length()));
    }
}
