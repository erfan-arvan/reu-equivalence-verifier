class Subject {
    int f(Object value) {
        if (value instanceof String text) {
            return text.length();
        }
        return -1;
    }
}
