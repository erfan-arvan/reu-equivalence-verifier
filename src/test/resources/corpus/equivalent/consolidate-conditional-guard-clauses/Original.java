class Subject {
    int clamp(int value) {
        if (value < 0) {
            return -1;
        }
        if (value > 100) {
            return -1;
        }
        return value * 2;
    }
}
