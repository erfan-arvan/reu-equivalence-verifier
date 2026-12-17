class Subject {
    StringBuilder trace = new StringBuilder();

    boolean test(String name, boolean value) {
        trace.append(name);
        return value;
    }

    String f() {
        if (test("a", false)) {
            return trace.toString();
        }
        if (test("b", true)) {
            return trace.toString();
        }
        return "none";
    }
}
