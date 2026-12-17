class Witness {
    public static Object run() {
        Subject s = new Subject();
        String result = s.check("a", "b");
        try {
            s.check("a", null);
        } catch (IllegalArgumentException e) {
            result += "," + e.getMessage();
        }
        return result;
    }
}
