class Witness {
    public static Object run() {
        Subject s = new Subject();
        try {
            return s.f(null);
        } catch (NullPointerException e) {
            return "caught, k=" + s.k;
        }
    }
}
