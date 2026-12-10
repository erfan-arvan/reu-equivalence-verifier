class Subject {
    int calls;

    int next() {
        calls++;
        return calls * 10;
    }

    int f(int limit) {
        int n = next();
        if (n > limit) {
            return 1;
        }
        return 0;
    }
}
