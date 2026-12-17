class Subject {
    int calls;

    void log(String message) {
        calls++;
    }

    int f(int a) {
        int doubled = a * 2;
        log("start");
        calls += a;
        return doubled + doubled * calls;
    }
}
