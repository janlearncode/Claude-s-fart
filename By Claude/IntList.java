/** Minimal growable int array (avoids boxing in java.util collections). */
final class IntList {
    int[] a;
    int size;

    IntList(int cap) { a = new int[Math.max(4, cap)]; }

    void add(int v) {
        if (size == a.length) grow();
        a[size++] = v;
    }

    /** Appends one region record: x, y, width, height, label index. */
    void addRect(int x, int y, int w, int h, int label) {
        if (size + 5 > a.length) grow();
        a[size] = x; a[size + 1] = y; a[size + 2] = w; a[size + 3] = h; a[size + 4] = label;
        size += 5;
    }

    private void grow() {
        int[] b = new int[a.length * 2];
        System.arraycopy(a, 0, b, 0, size);
        a = b;
    }
}
