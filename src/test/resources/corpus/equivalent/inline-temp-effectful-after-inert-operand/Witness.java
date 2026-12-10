class Witness {
    public static Object run() {
        Subject s = new Subject();
        int r = s.f(1);
        return r + "/" + s.calls;
    }
}
