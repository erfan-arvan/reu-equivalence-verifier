class Subject {
    int count;

    int f(boolean a, boolean b) {
        if (a) {
            count++;
        }
        if (b) {
            count++;
        }
        return count;
    }
}
