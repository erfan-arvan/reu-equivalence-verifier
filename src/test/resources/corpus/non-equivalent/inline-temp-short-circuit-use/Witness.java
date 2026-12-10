class Witness {
    public static Object run() {
        Subject s = new Subject();
        boolean r = s.f(false);
        return r + "/" + s.calls;
    }
}
