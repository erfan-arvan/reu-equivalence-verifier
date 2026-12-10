class Subject {
    static String log = "";

    int next() {
        log += "n";
        return 1;
    }

    String f() {
        int t = next();
        return new Box(t).v + log;
    }
}

class Box {
    static {
        Subject.log += "b";
    }

    int v;

    Box(int v) {
        this.v = v;
    }
}
