class Subject {
    int twice(int n) {
        int s = 0;
        for (int i = 0; i < n; i++) {
            s += i;
        }
        for (int j = 0; j < n; j++) {
            s += 2 * j;
        }
        return s;
    }
}
