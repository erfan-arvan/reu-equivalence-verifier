class Witness {
    public static Object run() {
        return new Subject().f(1, 5) + "," + new Subject().f(0, 5) + "," + new Subject().f(1, 1);
    }
}
