class Subject {
    int calls;

    int next() {
        calls++;
        return calls * 10;
    }

    int f(boolean c) {
        return c ? next() : 0;
    }
}
