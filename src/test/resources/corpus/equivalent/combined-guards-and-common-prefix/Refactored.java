class Subject {
    int calls;

    int next() {
        calls++;
        return calls;
    }

    void log() {
        calls += 10;
    }

    int f(int value) {
        if (value < 0 || value > 9) {
            return 0;
        }
        log();
        if (value == 5) {
            calls += 1;
        } else {
            calls += 2;
        }
        return calls;
    }
}
