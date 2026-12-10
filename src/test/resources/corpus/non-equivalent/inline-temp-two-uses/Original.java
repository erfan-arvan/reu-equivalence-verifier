class Subject {
    int calls;

    int next() {
        calls++;
        return calls * 10;
    }

    int f() {
        int t = next();
        return t + t;
    }
}
