class Subject {
    int score(int[] xs) {
        int total = 0;
        int maximum = Integer.MIN_VALUE;
        for (int index = 0; index < xs.length; index++) {
            total += xs[index];
            if (xs[index] > maximum) {
                maximum = xs[index];
            }
        }
        return total * 31 + maximum;
    }
}
