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
        int doubled = a * 2;
        log();
        return doubled + calls;
    }
}
