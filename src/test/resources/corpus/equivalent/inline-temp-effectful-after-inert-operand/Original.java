class Subject {
    int calls;

    int next() {
        calls++;
        return calls * 10;
    }

    int f(int k) {
        int t = next();
        return k + t;
    }
}
