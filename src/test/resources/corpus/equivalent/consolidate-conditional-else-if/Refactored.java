class Subject {
    String check(String name, String owner) {
        if (name == null || owner == null) {
            throw new IllegalArgumentException("missing");
        }
        return name + "/" + owner;
    }
}
