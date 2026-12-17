class Subject {
    int calls;

    void log(String message) {
        calls++;
    }

    int f(int a) {
        log("start");
        calls += a;
        int doubled = a * 2;
        return doubled + doubled * calls;
    }
}
