class Subject {
    int f(int value) {
        class Box {
            int get() {
                return value;
            }
        }
        return new Box().get();
    }
}
