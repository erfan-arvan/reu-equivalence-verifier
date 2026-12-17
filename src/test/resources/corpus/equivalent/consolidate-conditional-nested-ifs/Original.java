class Subject {
    int calls;
    int hits;

    boolean probe(int limit) {
        calls++;
        return calls <= limit;
    }

    int f(int x, int y) {
        if (probe(x)) {
            if (probe(y)) {
                hits++;
            }
        }
        return hits * 100 + calls;
    }
}
