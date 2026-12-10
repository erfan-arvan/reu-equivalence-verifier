class Subject {
    int parseAll(String[] a) {
        int s = 0;
        for (String x : a) {
            try {
                s += Integer.parseInt(x);
            } catch (NumberFormatException e) {
                s -= 100;
            }
        }
        return s;
    }
}
