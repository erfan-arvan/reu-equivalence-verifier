class Subject {
    Runnable f(int n) {
        return new Runnable() {
            public void run() {
                System.out.println(n);
            }
        };
    }
}
