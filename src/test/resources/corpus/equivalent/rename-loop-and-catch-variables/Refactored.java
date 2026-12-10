class Subject {
    int parseAll(String[] inputs) {
        int sum = 0;
        for (String input : inputs) {
            try {
                sum += Integer.parseInt(input);
            } catch (NumberFormatException invalidNumber) {
                sum -= 100;
            }
        }
        return sum;
    }
}
