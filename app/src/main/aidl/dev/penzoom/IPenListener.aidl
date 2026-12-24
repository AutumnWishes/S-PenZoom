package dev.penzoom;
oneway interface IPenListener {
    void state(int code, String message);
    void point(int kind, float x, float y, long when);
}
