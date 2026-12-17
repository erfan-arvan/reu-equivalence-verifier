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
        int t = next();
        return t + t + a;
    }
}
