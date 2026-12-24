class Subject {
    String label(String name, int count) {
        StringBuilder sb = new StringBuilder();
        return sb.append(name).append(':').append(count).toString();
    }
}
