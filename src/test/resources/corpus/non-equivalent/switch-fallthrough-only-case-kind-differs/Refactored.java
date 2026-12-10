class Subject {
    int f(int k) {
        int r = 0;
        switch (k) {
            case 1 -> {
                r += 1;
            }
            default -> {
                r += 2;
            }
        }
        return r;
    }
}
