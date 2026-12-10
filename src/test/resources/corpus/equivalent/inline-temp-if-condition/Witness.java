class Witness {
    public static Object run() {
        Subject s = new Subject();
        int r = s.f(5);
        return r + "/" + s.calls;
    }
}
