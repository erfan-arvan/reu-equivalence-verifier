class Subject {
    int calls;

    boolean probe() {
        calls++;
        return false;
    }

    int f(boolean a) {
        if (a) {
            return calls;
        }
        if (probe()) {
            return calls;
        }
        return -calls;
    }
}
