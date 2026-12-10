class Subject {
    static String primary() {
        return "primary";
    }

    static String fallback() {
        return "fallback";
    }

    String f(String prefix) {
        return prefix + fallback();
    }
}
