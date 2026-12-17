class Subject {
    int count;

    int f(int a, boolean b) {
        int limit = a * 2;
        if (limit > 10) {
            count++;
        }
        if (b) {
            count++;
        }
        return count;
    }
}
