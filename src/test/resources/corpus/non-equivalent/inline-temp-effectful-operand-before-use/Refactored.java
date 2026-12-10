class Subject {
    int calls;

    int next() {
        calls++;
        return calls * 10;
    }

    int f() {
        return next() * 10 + next();
    }
}
