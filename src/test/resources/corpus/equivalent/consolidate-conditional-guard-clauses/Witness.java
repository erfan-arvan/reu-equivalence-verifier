class Witness {
    public static Object run() {
        Subject s = new Subject();
        return s.clamp(-5) + "," + s.clamp(50) + "," + s.clamp(500);
    }
}
