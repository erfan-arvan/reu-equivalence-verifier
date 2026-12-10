class Subject {
    int f(int n) {
        class Box {
            int get() {
                return n;
            }
        }
        return new Box().get();
    }
}
