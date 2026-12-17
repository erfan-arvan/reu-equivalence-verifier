class Subject {
    int calls;

    int next() {
        calls++;
        return calls;
    }

    void log() {
        calls += 10;
    }

    int f() {
        int t = next();
        log();
        return t + 1;
    }
}
