class Subject {
    int twice(int n) {
        int s = 0;
        for (int i = 0; i < n; i++) {
            s += i;
        }
        for (int i = 0; i < n; i++) {
            s += 2 * i;
        }
        return s;
    }
}
