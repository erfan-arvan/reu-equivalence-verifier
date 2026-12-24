class Subject {
    int calls;

    int classify(int a) {
        calls++;
        if (a > 10) {
            return calls + 100;
        }
        return calls;
    }
}
