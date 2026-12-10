class Subject {
    int f(int k) {
        int r = 0;
        switch (k) {
            case 1 -> r += 1;
            case 2 -> r += 10;
            default -> r += 100;
        }
        return r;
    }
}
