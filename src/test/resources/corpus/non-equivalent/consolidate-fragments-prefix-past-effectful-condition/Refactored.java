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
        log("start");
        if (ready()) {
            log("yes");
        } else {
            log("no");
        }
        return trace.toString();
    }
}
