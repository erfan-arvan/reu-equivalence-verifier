class Subject {
    Integer boxed() {
        return 7;
    }

    int pick(int v) {
        return 1;
    }

    int pick(Integer v) {
        return 2;
    }

    int f() {
        int t = boxed();
        return pick(t);
    }
}
