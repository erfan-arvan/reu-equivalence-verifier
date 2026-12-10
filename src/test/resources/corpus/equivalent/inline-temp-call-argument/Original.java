class Subject {
    int scale(int v) {
        return v * 3;
    }

    int combine(int a, int b) {
        return a * 100 + b;
    }

    int f(int x) {
        int s = scale(x);
        return combine(3, s);
    }
}
