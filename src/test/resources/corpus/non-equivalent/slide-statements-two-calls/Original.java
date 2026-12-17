class Subject {
    StringBuilder trace = new StringBuilder();

    void open() {
        trace.append("open;");
    }

    void close() {
        trace.append("close;");
    }

    String f() {
        open();
        close();
        return trace.toString();
    }
}
