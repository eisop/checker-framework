import viewpointtest.quals.A;
import viewpointtest.quals.B;
import viewpointtest.quals.ReceiverDependentQual;

// StoredFieldTypeUse uses these fields after this class has been checked and its types have been
// stored in the elements.
class StoredFieldType {
    static class Box<T> {}

    @ReceiverDependentQual Object object;

    @ReceiverDependentQual Box<@ReceiverDependentQual Object> generic;

    @ReceiverDependentQual Object @ReceiverDependentQual [] array;

    @A Box<@B Object> fixed;
}
