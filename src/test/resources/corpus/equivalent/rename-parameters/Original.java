class Subject {
    private int base = 7;

    String f(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int k = 0; k < n; k++) {
            b.append(s).append(k + base);
        }
        return b.toString();
    }
}
