class Witness {
    public static Object run() {
        Subject s = new Subject();
        return s.classify(3) + "," + s.classify(42);
    }
}
