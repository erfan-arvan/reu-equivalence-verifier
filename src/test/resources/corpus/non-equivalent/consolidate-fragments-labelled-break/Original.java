class Subject {
    int count;

    int f(boolean c, boolean stop) {
        check:
        if (c) {
            if (stop) {
                break check;
            }
            count++;
        } else {
            count++;
        }
        return count;
    }
}
