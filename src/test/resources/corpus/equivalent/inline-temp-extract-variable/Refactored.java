class Subject {
    int scale(int v) {
        return v * 3;
    }

    int f(int a, int b) {
        int scaled = scale(a);
        return scaled * 2 + b;
    }
}
