class Subject {
    StringBuilder trace = new StringBuilder();

    void log(String event) {
        trace.append(event).append(';');
    }

    String f(int amount) {
        if (amount > 100) {
            log("large");
            log("done");
        } else {
            log("small");
            log("done");
        }
        return trace.toString();
    }
}
