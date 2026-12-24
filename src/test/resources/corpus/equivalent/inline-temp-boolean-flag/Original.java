class Subject {
    int calls;

    int classify(int a) {
        calls++;
        boolean big = a > 10;
        if (big) {
            return calls + 100;
        }
        return calls;
    }
}
