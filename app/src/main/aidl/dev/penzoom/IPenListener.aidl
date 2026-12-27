package dev.penzoom;
oneway interface IPenListener {
    void state(int code, String message);
    void point(int kind, float x, float y, long when, long stroke);
    void output(long stroke, int code, String message);
}
