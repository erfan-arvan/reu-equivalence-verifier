class Subject {
    String describe(Object o) {
        return "object";
    }

    String describe(String s) {
        return "string";
    }

    String f(String s) {
        return describe(s);
    }
}
