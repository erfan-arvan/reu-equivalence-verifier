class Subject {
    int clamp(int value) {
        if (value < 0 || value > 100) {
            return -1;
        }
        return value * 2;
    }
}
