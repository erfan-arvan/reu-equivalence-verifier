class Subject {
    int calls;

    int next() {
        calls++;
        return calls;
    }

    void log() {
        calls += 10;
    }

    int f(int a) {
        log();
        return a * 2 + calls;
    }
}
