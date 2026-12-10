class Subject {
    int pick(int v) {
        return 1;
    }

    int pick(long v) {
        return 2;
    }

    int f() {
        return pick(5);
    }
}
