package org.checkerframework.framework.source;

import org.checkerframework.checker.compilermsgs.qual.CompilerMessageKey;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.checkerframework.dataflow.expression.JavaExpressionParseException;
import org.checkerframework.dataflow.qual.Pure;
import org.checkerframework.dataflow.qual.SideEffectFree;
import org.checkerframework.framework.qual.AnnotatedFor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.tools.Diagnostic;

/**
 * A {@code DiagMessage} is a kind, a message key, and arguments. The message key will be expanded
 * according to the user locale. Any arguments will then be interpolated into the localized message.
 * A {@code DiagMessage} may also carry suggested fixes, see {@link #withFixes}, and a note that
 * explains it, see {@link #withNote}.
 *
 * <p>By contrast, {@code javax.tools.Diagnostic} has just a string message.
 */
@AnnotatedFor("nullness")
public class DiagMessage {
    /** The kind of message. */
    private final Diagnostic.Kind kind;

    /** The message key. */
    private final @CompilerMessageKey String messageKey;

    /** The arguments that will be interpolated into the localized message. */
    private final Object[] args;

    /**
     * Machine-applicable suggested fixes for this diagnostic, or an empty list if there are none.
     * Always unmodifiable. A host (such as the Error Prone plugin) may offer these through its own
     * fix / patch pipeline; standalone javac ignores them. Expressed in the framework-agnostic
     * {@link SuggestedFixData} representation, so the Checker Framework core has no dependency on
     * any host framework.
     *
     * <p>Deliberately excluded from {@link #equals} and {@link #hashCode}: two diagnostics with the
     * same kind, key, and arguments are considered equal regardless of any attached fixes, which
     * are auxiliary metadata.
     */
    private final List<SuggestedFixData> fixes;

    /**
     * A note that explains this diagnostic, or null if there is none. It is appended to the message
     * text on a line of its own; it is not one of the arguments of this diagnostic, so {@code
     * -Adetailedmsgtext} does not print it as an argument, and {@code -Anomsgtext} does not print
     * it. Like the fixes, it does not take part in {@link #equals} and {@link #hashCode}.
     */
    private final @Nullable DiagMessage note;

    /** Shared empty fix list. */
    private static final List<SuggestedFixData> EMPTY_FIXES = Collections.emptyList();

    /**
     * Cached hash code. Lazily computed on first call to {@link #hashCode()} and gated by {@link
     * #hashCodeComputed}.
     */
    private transient int hashCodeCache = 0;

    /** True if {@link #hashCodeCache} contains the current hash code. */
    private transient boolean hashCodeComputed = false;

    /** Shared empty args array, returned for no-arg DiagMessages instead of allocating. */
    private static final Object[] EMPTY_ARGS = new Object[0];

    /**
     * Create a DiagMessage.
     *
     * @param kind the kind of message
     * @param messageKey the message key
     * @param args the arguments that will be interpolated into the localized message
     */
    public DiagMessage(
            Diagnostic.Kind kind, @CompilerMessageKey String messageKey, Object... args) {
        this.kind = kind;
        this.messageKey = messageKey;
        if (args == null || args.length == 0) {
            // Share a single empty array instead of allocating one per no-arg DiagMessage.
            this.args = EMPTY_ARGS; /*null->nn*/
        } else {
            this.args = Arrays.copyOf(args, args.length);
        }
        this.fixes = EMPTY_FIXES;
        this.note = null;
    }

    /**
     * Create a DiagMessage with explicit fixes and note. Used internally by {@link #withFixes} and
     * {@link #withNote}.
     *
     * @param kind the kind of message
     * @param messageKey the message key
     * @param args the arguments that will be interpolated into the localized message
     * @param fixes the suggested fixes, an unmodifiable list
     * @param note a note that explains the diagnostic, or null
     */
    private DiagMessage(
            Diagnostic.Kind kind,
            @CompilerMessageKey String messageKey,
            Object[] args,
            List<SuggestedFixData> fixes,
            @Nullable DiagMessage note) {
        this.kind = kind;
        this.messageKey = messageKey;
        this.args = args;
        this.fixes = fixes;
        this.note = note;
    }

    /**
     * Creates a DiagMessage corresponding to the given Java Expression parse exception.
     *
     * @param jppe a Java Expression parse exception
     */
    public DiagMessage(JavaExpressionParseException jppe) {
        this(Diagnostic.Kind.ERROR, jppe.getErrorKey(), jppe.getArgs());
    }

    /**
     * Create a DiagMessage with kind ERROR.
     *
     * @param messageKey the message key
     * @param args the arguments that will be interpolated into the localized message
     * @return a new DiagMessage
     */
    public static DiagMessage error(@CompilerMessageKey String messageKey, Object... args) {
        return new DiagMessage(Diagnostic.Kind.ERROR, messageKey, args);
    }

    /**
     * Create a DiagMessage with kind MANDATORY_WARNING.
     *
     * @param messageKey the message key
     * @param args the arguments that will be interpolated into the localized message
     * @return a new DiagMessage
     */
    public static DiagMessage warning(@CompilerMessageKey String messageKey, Object... args) {
        return new DiagMessage(Diagnostic.Kind.MANDATORY_WARNING, messageKey, args);
    }

    /**
     * Returns the kind of this DiagMessage.
     *
     * @return the kind of this DiagMessage
     */
    public Diagnostic.Kind getKind() {
        return this.kind;
    }

    /**
     * Returns the message key of this DiagMessage.
     *
     * @return the message key of this DiagMessage
     */
    public @CompilerMessageKey String getMessageKey() {
        return this.messageKey;
    }

    /**
     * Returns the customized optional arguments for the message.
     *
     * @return the customized optional arguments for the message
     */
    public Object[] getArgs() {
        return this.args;
    }

    /**
     * Returns the suggested fixes for this diagnostic (possibly empty). The returned list is
     * unmodifiable.
     *
     * @return the suggested fixes for this diagnostic
     */
    public List<SuggestedFixData> getFixes() {
        return this.fixes;
    }

    /**
     * Returns a copy of this {@code DiagMessage} with the given suggested fix added, or this
     * instance if {@code fix} is null. Does not modify this instance.
     *
     * @param fix a suggested fix for this diagnostic, or null if none could be computed
     * @return a copy of this DiagMessage with {@code fix} added, or this instance if {@code fix} is
     *     null
     */
    public DiagMessage withFix(@Nullable SuggestedFixData fix) {
        if (fix == null) {
            return this;
        }
        return withFixes(Collections.singletonList(fix));
    }

    /**
     * Returns a copy of this {@code DiagMessage} with the given suggested fixes added (as
     * alternatives). Does not modify this instance.
     *
     * @param moreFixes suggested fixes for this diagnostic
     * @return a copy of this DiagMessage with {@code moreFixes} added
     */
    public DiagMessage withFixes(List<SuggestedFixData> moreFixes) {
        if (moreFixes.isEmpty()) {
            return this;
        }
        List<SuggestedFixData> combined = new ArrayList<>(this.fixes.size() + moreFixes.size());
        combined.addAll(this.fixes);
        combined.addAll(moreFixes);
        return new DiagMessage(
                this.kind,
                this.messageKey,
                this.args,
                Collections.unmodifiableList(combined),
                this.note);
    }

    /**
     * Returns the note that explains this diagnostic, or null if there is none.
     *
     * @return the note that explains this diagnostic, or null
     * @see #withNote
     */
    public @Nullable DiagMessage getNote() {
        return note;
    }

    /**
     * Returns a copy of this {@code DiagMessage} with a note that explains it, which replaces any
     * note that this instance has. The note is appended to the message text on a line of its own;
     * it is not an argument of this diagnostic. Does not modify this instance.
     *
     * @param noteKey the message key of the note
     * @param noteArgs the arguments that will be interpolated into the localized note
     * @return a copy of this DiagMessage with the note
     */
    public DiagMessage withNote(@CompilerMessageKey String noteKey, Object... noteArgs) {
        return new DiagMessage(
                this.kind,
                this.messageKey,
                this.args,
                this.fixes,
                new DiagMessage(Diagnostic.Kind.NOTE, noteKey, noteArgs));
    }

    @Override
    public boolean equals(@Nullable Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof DiagMessage)) {
            return false;
        }

        DiagMessage other = (DiagMessage) obj;

        return (kind == other.kind
                && messageKey.equals(other.messageKey)
                && Arrays.equals(args, other.args));
    }

    @Pure
    @Override
    public int hashCode() {
        if (!hashCodeComputed) {
            int h = (kind == null ? 0 : kind.hashCode());
            h = 31 * h + (messageKey == null ? 0 : messageKey.hashCode());
            h = 31 * h + Arrays.hashCode(args);
            hashCodeCache = h == 0 ? 1 : h;
            hashCodeComputed = true;
        }
        return hashCodeCache;
    }

    @SideEffectFree
    @Override
    public String toString() {
        if (args.length == 0) {
            return messageKey;
        }

        return kind + messageKey + " : " + Arrays.toString(args);
    }

    /**
     * Returns the concatenation of the lists.
     *
     * @param list1 a list of DiagMessage, or null
     * @param list2 a list of DiagMessage, or null
     * @return the concatenation of the lists
     */
    public static @Nullable List<DiagMessage> mergeLists(
            @Nullable List<DiagMessage> list1, @Nullable List<DiagMessage> list2) {
        if (list1 == null || list1.isEmpty()) {
            return list2;
        } else if (list2 == null || list2.isEmpty()) {
            return list1;
        } else {
            List<DiagMessage> result = new ArrayList<>(list1.size() + list2.size());
            result.addAll(list1);
            result.addAll(list2);
            return result;
        }
    }
}
