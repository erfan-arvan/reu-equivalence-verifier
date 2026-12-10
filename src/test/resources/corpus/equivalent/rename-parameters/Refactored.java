class Subject {
    private int base = 7;

    String f(String text, int repetitions) {
        StringBuilder builder = new StringBuilder();
        for (int k = 0; k < repetitions; k++) {
            builder.append(text).append(k + base);
        }
        return builder.toString();
    }
}
