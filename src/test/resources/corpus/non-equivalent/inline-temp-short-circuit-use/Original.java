class Subject {
    int calls;

    int next() {
        calls++;
        return calls * 10;
    }

    boolean f(boolean flag) {
        int t = next();
        return flag && t > 0;
    }
}
