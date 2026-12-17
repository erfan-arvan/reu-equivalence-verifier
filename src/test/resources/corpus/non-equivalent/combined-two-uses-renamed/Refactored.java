class Subject {
    int calls;

    int next() {
        calls++;
        return calls;
    }

    void log() {
        calls += 10;
    }

    int f(int b) {
        return next() + next() + b;
    }
}
