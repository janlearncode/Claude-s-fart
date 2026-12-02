/**
 * Simple alternatives used only for experiments (java Main --algo=...).
 * They are valid partitions but not minimal.
 */
final class BaselinePartitioners {

    /** One region per maximal same-label run in each row, cut at parent boundaries. */
    static IntList rows(SpatialMap m) {
        final int W = m.W, H = m.H, px = m.px;
        final byte[] lab = m.cell;
        IntList out = new IntList(1024);
        for (int y = 0; y < H; y++) {
            int row = y * W, x = 0;
            while (x < W) {
                int s = x, l = lab[row + x];
                x++;
                while (x < W && x % px != 0 && lab[row + x] == l) x++;
                out.addRect(s, y, x - s, 1, l);
            }
        }
        return out;
    }

    /**
     * Scan-line greedy: at the first uncovered cell (scan order y, then x) grow
     * the widest run to the right, then grow upward while the whole run fits.
     * If columnFirst is true, grow upward first and then to the right.
     */
    static IntList greedy(SpatialMap m, boolean columnFirst) {
        final int W = m.W, H = m.H, px = m.px, py = m.py;
        final byte[] lab = m.cell;
        boolean[] used = new boolean[W * H];
        IntList out = new IntList(1024);
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int idx = y * W + x;
                if (used[idx]) continue;
                int l = lab[idx];
                int xEnd = (x / px + 1) * px, yEnd = (y / py + 1) * py;   // parent block limits
                int w, h;
                if (!columnFirst) {
                    w = 1;
                    while (x + w < xEnd && !used[idx + w] && lab[idx + w] == l) w++;
                    h = 1;
                    grow:
                    while (y + h < yEnd) {
                        int b = (y + h) * W + x;
                        for (int i = 0; i < w; i++) if (used[b + i] || lab[b + i] != l) break grow;
                        h++;
                    }
                } else {
                    h = 1;
                    while (y + h < yEnd && !used[idx + h * W] && lab[idx + h * W] == l) h++;
                    w = 1;
                    grow:
                    while (x + w < xEnd) {
                        for (int j = 0; j < h; j++) {
                            int c = (y + j) * W + x + w;
                            if (used[c] || lab[c] != l) break grow;
                        }
                        w++;
                    }
                }
                for (int j = 0; j < h; j++) {
                    int b = (y + j) * W + x;
                    for (int i = 0; i < w; i++) used[b + i] = true;
                }
                out.addRect(x, y, w, h, l);
            }
        }
        return out;
    }
}
