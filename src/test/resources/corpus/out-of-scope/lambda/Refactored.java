import java.util.function.IntUnaryOperator;

class Subject {
    int f(int offset) {
        IntUnaryOperator addOffset = value -> value + offset;
        return addOffset.applyAsInt(1);
    }
}
