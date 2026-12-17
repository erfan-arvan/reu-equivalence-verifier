class Subject {
    int limit;
    int used;

    int f(boolean c) {
        if (c) {
            used = 1;
        } else {
            used = 2;
        }
        int limit = 5;
        return limit + used;
    }
}
