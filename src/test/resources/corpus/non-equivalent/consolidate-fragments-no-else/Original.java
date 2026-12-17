class Subject {
    int count;

    int f(boolean c) {
        if (c) {
            count += 10;
            count++;
        }
        return count;
    }
}
