class Subject {
    StringBuilder trace = new StringBuilder();

    void log(String event) {
        trace.append(event).append(';');
    }

    boolean ready() {
        log("check");
        return true;
    }

    String f() {
        if (ready()) {
            log("start");
            log("yes");
        } else {
            log("start");
            log("no");
        }
        return trace.toString();
    }
}
