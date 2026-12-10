class Subject {
    int calls = 7;

    int f() {
        int t = calls;
        calls = 0;
        return t;
    }
}
