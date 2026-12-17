class Subject {
    int f(int a) {
        a = -a;
        if (a > 0) {
            return a * 10;
        } else {
            return a * 100;
        }
    }
}
