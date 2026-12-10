class Witness {
    public static Object run() {
        return new Subject().s().replace("\n", "<LF>");
    }
}
