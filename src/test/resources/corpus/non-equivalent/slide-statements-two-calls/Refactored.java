class Subject {
    StringBuilder trace = new StringBuilder();

    void open() {
        trace.append("open;");
    }

    void close() {
        trace.append("close;");
    }

    String f() {
        close();
        open();
        return trace.toString();
    }
}
