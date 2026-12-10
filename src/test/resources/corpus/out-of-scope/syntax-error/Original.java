class Subject {
    int score(int[] xs) {
        int t = 0;
        int m = Integer.MIN_VALUE;
        for (int i = 0; i < xs.length; i++) {
            t += xs[i];
            if (xs[i] > m) {
                m = xs[i];
            }
        }
        return t * 31 + m;
    }
}
