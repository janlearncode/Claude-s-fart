import java.util.HashMap;
import java.util.Random;

/**
 * Randomised self-test.
 *
 *   java SelfTest [trials=3000] [seed=1]
 *
 * 1. Small maps (up to 36 cells): the optimal partitioner's region count must
 *    equal the true minimum found by exhaustive search, and the output must
 *    pass Validator.
 * 2. Medium maps (up to 96x96): every algorithm must produce valid output and
 *    the optimal partitioner must never use more regions than the greedy ones.
 */
public class SelfTest {

    public static void main(String[] args) throws Exception {
        int trials = args.length > 0 ? Integer.parseInt(args[0]) : 3000;
        long seed = args.length > 1 ? Long.parseLong(args[1]) : 1;
        Random rnd = new Random(seed);

        int small = 0;
        for (int t = 0; t < trials; t++) {
            int W = 1 + rnd.nextInt(7), H = 1 + rnd.nextInt(7);
            if (W * H > 36) continue;
            SpatialMap m = randomMap(rnd, W, H);
            IntList r = OptimalPartitioner.partition(m, true);
            check(m, r, "optimal");
            int best = bruteForce(m);
            if (r.size / 5 != best) {
                System.out.println("NOT OPTIMAL: got " + r.size / 5 + ", minimum " + best);
                System.out.println(render(m));
                System.exit(1);
            }
            small++;
        }
        System.out.println("small maps: " + small + " checked, all optimal and valid");

        int medium = 0;
        long sumOpt = 0, sumGreedy = 0;
        for (int t = 0; t < Math.max(1, trials / 10); t++) {
            int W = 1 + rnd.nextInt(96), H = 1 + rnd.nextInt(96);
            SpatialMap m = randomMap(rnd, W, H);
            IntList opt = OptimalPartitioner.partition(m, true);
            check(m, opt, "optimal");
            String[] others = {"chordgreedy", "greedy", "greedycol", "rows"};
            for (String a : others) {
                IntList r = Main.run(m, a);
                check(m, r, a);
                if (r.size < opt.size) { System.out.println("optimal beaten by " + a); System.exit(1); }
                if (a.equals("greedy")) sumGreedy += r.size / 5;
            }
            sumOpt += opt.size / 5;
            medium++;
        }
        System.out.println("medium maps: " + medium + " checked, all valid; optimal regions " + sumOpt
                + " vs greedy " + sumGreedy);
        System.out.println("SELF-TEST PASSED");
    }

    static void check(SpatialMap m, IntList r, String algo) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        Main.write(m, r, bos);
        Validator.Result res = Validator.validate(m, bos.toByteArray());
        if (!res.ok) {
            System.out.println("INVALID output from " + algo + ": " + res.errors);
            System.out.println(render(m));
            System.exit(1);
        }
    }

    /** Random map built by painting random rectangles, then sprinkling noise (creates holes, pinches, L-shapes). */
    static SpatialMap randomMap(Random rnd, int W, int H) {
        int labels = 1 + rnd.nextInt(4);
        StringBuilder sb = new StringBuilder();
        int px = divisor(rnd, W), py = divisor(rnd, H);
        sb.append(W).append(',').append(H).append(",1,").append(px).append(',').append(py).append(",1\n");
        for (int i = 0; i < labels; i++) sb.append((char) ('A' + i)).append(",L").append(i).append('\n');
        sb.append('\n');
        char[] g = new char[W * H];
        java.util.Arrays.fill(g, 'A');
        int paints = rnd.nextInt(2 + W * H / 4);
        for (int k = 0; k < paints; k++) {
            int x0 = rnd.nextInt(W), y0 = rnd.nextInt(H);
            int x1 = x0 + rnd.nextInt(W - x0), y1 = y0 + rnd.nextInt(H - y0);
            char c = (char) ('A' + rnd.nextInt(labels));
            for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) g[y * W + x] = c;
        }
        int noise = rnd.nextInt(1 + W * H / 6);
        for (int k = 0; k < noise; k++) g[rnd.nextInt(W * H)] = (char) ('A' + rnd.nextInt(labels));
        for (int y = 0; y < H; y++) { sb.append(g, y * W, W); sb.append('\n'); }
        return SpatialMap.parse(sb.toString().getBytes());
    }

    static int divisor(Random rnd, int n) {
        while (true) { int d = 1 + rnd.nextInt(n); if (n % d == 0) return d; }
    }

    static String render(SpatialMap m) {
        StringBuilder sb = new StringBuilder();
        sb.append(m.W).append('x').append(m.H).append(" parent ").append(m.px).append('x').append(m.py).append('\n');
        for (int y = 0; y < m.H; y++) {
            for (int x = 0; x < m.W; x++) sb.append((char) ('A' + m.cell[y * m.W + x]));
            sb.append('\n');
        }
        return sb.toString();
    }

    // ---------------- exhaustive minimum (memoised search over covered-cell bitmasks)
    static int bruteForce(SpatialMap m) {
        return solve(m, 0L, new HashMap<Long, Integer>());
    }

    private static int solve(SpatialMap m, long mask, HashMap<Long, Integer> memo) {
        int N = m.W * m.H;
        long full = (N == 64) ? -1L : (1L << N) - 1;
        if (mask == full) return 0;
        Integer c = memo.get(mask);
        if (c != null) return c;
        int first = Long.numberOfTrailingZeros(~mask);          // first uncovered cell in scan order
        int x = first % m.W, y = first / m.W, l = m.cell[first];
        int xEnd = Math.min(m.W, (x / m.px + 1) * m.px), yEnd = Math.min(m.H, (y / m.py + 1) * m.py);
        int best = Integer.MAX_VALUE;
        for (int w = 1; x + w <= xEnd; w++) {
            int ci = y * m.W + x + w - 1;
            if ((mask >>> ci & 1) != 0 || m.cell[ci] != l) break;
            long rect = 0;
            for (int h = 1; y + h <= yEnd; h++) {
                boolean ok = true;
                long row = 0;
                for (int i = 0; i < w; i++) {
                    int cj = (y + h - 1) * m.W + x + i;
                    if ((mask >>> cj & 1) != 0 || m.cell[cj] != l) { ok = false; break; }
                    row |= 1L << cj;
                }
                if (!ok) break;
                rect |= row;
                best = Math.min(best, 1 + solve(m, mask | rect, memo));
            }
        }
        memo.put(mask, best);
        return best;
    }
}
