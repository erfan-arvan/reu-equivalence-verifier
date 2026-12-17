class Subject {
    int total;

    int f(boolean member, int price) {
        if (member) {
            total = price - price / 10;
            return total * 2;
        } else {
            total = price;
            return total * 2;
        }
    }
}
