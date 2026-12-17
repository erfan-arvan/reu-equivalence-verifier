class Subject {
    int count;

    int f(boolean a, boolean b) {
        if (a || b) {
            count++;
        }
        return count;
    }
}
