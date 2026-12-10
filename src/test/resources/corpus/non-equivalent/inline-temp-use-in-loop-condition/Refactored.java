class Subject {
    int calls;

    int next() {
        calls++;
        return 3 - calls;
    }

    int f() {
        int i = 0;
        while (i < next()) {
            i++;
        }
        return i;
    }
}
