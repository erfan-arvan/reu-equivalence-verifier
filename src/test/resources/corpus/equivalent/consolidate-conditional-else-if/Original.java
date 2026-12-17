class Subject {
    String check(String name, String owner) {
        if (name == null) {
            throw new IllegalArgumentException("missing");
        } else if (owner == null) {
            throw new IllegalArgumentException("missing");
        }
        return name + "/" + owner;
    }
}
