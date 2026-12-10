class Subject {
    int calls;

    int next() {
        calls++;
        return calls * 10;
    }

    int f(boolean c) {
        int t = next();
        return c ? t : 0;
    }
}
