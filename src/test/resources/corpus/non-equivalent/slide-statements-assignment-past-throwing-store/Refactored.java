class Subject {
    int[] data = new int[2];

    int f(int i) {
        int progress = 0;
        try {
            data[i] = 7;
            progress = 1;
            progress = 2;
        } catch (ArrayIndexOutOfBoundsException e) {
            return progress;
        }
        return progress;
    }
}
