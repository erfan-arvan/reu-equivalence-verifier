class Subject {
    int calls;

    int next() {
        calls++;
        return calls * 10;
    }

    int f(int k) {
        return k + next();
    }
}
