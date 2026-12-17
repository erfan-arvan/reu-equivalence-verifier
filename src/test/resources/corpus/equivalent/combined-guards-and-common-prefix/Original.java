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
        if (a < 0) {
            return 0;
        }
        if (a > 9) {
            return 0;
        }
        if (a == 5) {
            log();
            calls += 1;
        } else {
            log();
            calls += 2;
        }
        return calls;
    }
}
