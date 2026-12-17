class Subject {
    int f(int a, int b, boolean c) {
        int r = 0;
        if (c) {
            int lo = a - b;
            int hi = a + b;
            r = lo * hi + lo - hi;
        }
        return r;
    }
}
