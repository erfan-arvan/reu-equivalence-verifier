class Witness {
    public static Object run() {
        Subject s = new Subject();
        return s.f(7, 2, true) + "," + s.f(7, 2, false);
    }
}
