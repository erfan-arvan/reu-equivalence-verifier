class Subject {
    String label(String name, int count) {
        return new StringBuilder().append(name).append(':').append(count).toString();
    }
}
