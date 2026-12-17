class Subject {
    StringBuilder trace = new StringBuilder();

    void log(String event) {
        trace.append(event).append(';');
    }

    String f(int level) {
        log("start");
        if (level > 3) {
            log("high");
        } else {
            log("low");
        }
        return trace.toString();
    }
}
