class Subject {
    int calls;

    int next() {
        calls++;
        return calls * 10;
    }

    boolean f(boolean flag) {
        return flag && next() > 0;
    }
}
