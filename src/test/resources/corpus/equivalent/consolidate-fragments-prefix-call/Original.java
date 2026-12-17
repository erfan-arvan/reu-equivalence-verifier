class Subject {
    StringBuilder trace = new StringBuilder();

    void log(String event) {
        trace.append(event).append(';');
    }

    String f(int level) {
        if (level > 3) {
            log("start");
            log("high");
        } else {
            log("start");
            log("low");
        }
        return trace.toString();
    }
}
