class Subject {
    int calls;

    int next() {
        calls++;
        return 3 - calls;
    }

    int f() {
        int i = 0;
        int t = next();
        while (i < t) {
            i++;
        }
        return i;
    }
}
