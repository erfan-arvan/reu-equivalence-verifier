class Witness {
    public static Object run() {
        return new Subject().f(500) + "|" + new Subject().f(5);
    }
}
