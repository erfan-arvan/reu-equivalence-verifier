class Subject {
    int count;

    int f(boolean c, boolean stop) {
        check:
        if (c) {
            if (stop) {
                break check;
            }
        } else {
        }
        count++;
        return count;
    }
}
