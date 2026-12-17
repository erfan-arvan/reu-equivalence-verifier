class Subject {
    boolean f(int a, int b) {
        int sum = a + b;
        if (sum > 0) {
            if (b > 0) {
                return true;
            }
        }
        return false;
    }
}
