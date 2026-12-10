class Subject {
    int pick(int v) {
        return 1;
    }

    int pick(long v) {
        return 2;
    }

    int f() {
        long t = 5;
        return pick(t);
    }
}
