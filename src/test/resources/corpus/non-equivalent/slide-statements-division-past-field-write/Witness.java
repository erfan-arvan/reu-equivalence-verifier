class Witness {
    public static Object run() {
        Subject s = new Subject();
        try {
            return s.f(1, 0);
        } catch (ArithmeticException e) {
            return "caught, k=" + s.k;
        }
    }
}
