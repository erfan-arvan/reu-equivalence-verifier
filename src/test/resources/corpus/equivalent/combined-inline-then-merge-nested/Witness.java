class Witness {
    public static Object run() {
        Subject s = new Subject();
        return s.f(1, 2) + "," + s.f(-5, 2) + "," + s.f(3, -1);
    }
}
