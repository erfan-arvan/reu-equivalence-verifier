class Subject {
    Runnable f(int count) {
        return new Runnable() {
            public void run() {
                System.out.println(count);
            }
        };
    }
}
