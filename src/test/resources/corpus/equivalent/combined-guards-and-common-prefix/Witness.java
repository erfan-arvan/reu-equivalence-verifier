class Witness {
    public static Object run() {
        return new Subject().f(-1) + "," + new Subject().f(5) + "," + new Subject().f(6) + "," + new Subject().f(12);
    }
}
