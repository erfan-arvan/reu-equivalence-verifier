class Witness {
    public static Object run() {
        Subject s = new Subject();
        int r = s.f(false);
        return r + "/" + s.calls;
    }
}
