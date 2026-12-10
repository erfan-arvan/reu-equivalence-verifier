class Witness {
    public static Object run() {
        Subject s = new Subject();
        return s.clamp(-5, 0, 10) + "," + s.clamp(5, 0, 10) + "," + s.clamp(50, 0, 10);
    }
}
