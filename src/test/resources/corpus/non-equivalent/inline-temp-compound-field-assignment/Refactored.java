class Subject {
    int calls;

    int next() {
        calls++;
        return calls * 10;
    }

    int f() {
        calls += next();
        return calls;
    }
}
