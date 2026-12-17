class Subject {
    int count;

    int f(int a, boolean b) {
        if (a * 2 > 10 || b) {
            count++;
        }
        return count;
    }
}
