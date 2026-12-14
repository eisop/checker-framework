import java.util.List;

interface Lib {
    List<Bounded<?>> get();
}

interface Bounded<T extends CharSequence> {}
