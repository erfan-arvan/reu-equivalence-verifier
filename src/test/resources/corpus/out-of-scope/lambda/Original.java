import java.util.function.IntUnaryOperator;

class Subject {
    int f(int a) {
        IntUnaryOperator op = x -> x + a;
        return op.applyAsInt(1);
    }
}
