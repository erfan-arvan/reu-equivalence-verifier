class Witness {
    public static Object run() {
        Subject s = new Subject();
        return s.f(true, 50) + "," + s.f(false, 50);
    }
}
