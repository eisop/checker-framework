import viewpointtest.quals.A;
import viewpointtest.quals.B;

class StoredFieldTypeUse {
    void compatible(@A StoredFieldType a, @B StoredFieldType b) {
        @A Object objectA = a.object;
        @B Object objectB = b.object;
        StoredFieldType.@A Box<@A Object> genericA = a.generic;
        StoredFieldType.@B Box<@B Object> genericB = b.generic;
        @A Object @A [] arrayA = a.array;
        StoredFieldType.@A Box<@B Object> fixed = b.fixed;
    }

    void incompatible(@A StoredFieldType a) {
        // :: error: (assignment.type.incompatible)
        @B Object object = a.object;
        // :: error: (assignment.type.incompatible)
        StoredFieldType.@A Box<@B Object> generic = a.generic;
        // :: error: (assignment.type.incompatible)
        @B Object @A [] array = a.array;
    }
}
