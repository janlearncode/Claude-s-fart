import java.util.Arrays;

/**
 * Minimum-rectangle partition of a labelled grid, restricted to parent blocks.
 *
 * Geometry on the lattice
 * -----------------------
 * Lattice point (X, Y), 0 <= X <= W, 0 <= Y <= H, is the corner shared by
 * cells (X-1, Y-1), (X, Y-1), (X-1, Y), (X, Y).
 *
 *   hOpen[Y*W + X]      horizontal unit edge on line Y between cells (X, Y-1) and (X, Y)
 *   vOpen[y*(W+1) + X]  vertical   unit edge on line X between cells (X-1, y) and (X, y)
 *
 * An edge is "open" when both cells have the same label and lie in the same
 * parent block; a region boundary is a closed edge. Cutting an edge closes it.
 *
 *   reflex point : exactly 3 of its 4 cells form one region  (exactly one open
 *                  edge horizontally and exactly one open edge vertically)
 *   full point   : all 4 edges open (strictly inside a region)
 *   chord        : axis-parallel segment of open edges joining two reflex
 *                  points through full points only
 *
 * Classic result (Lipski et al. 1979, Ohtsuki 1982, Ferrari et al. 1979):
 * the minimum number of rectangles in a partition of a rectilinear region is
 *      R - L + C - H
 * (R reflex points, L = maximum number of pairwise non-intersecting chords,
 *  C connected components, H holes). Horizontal chords only intersect vertical
 * chords, so the chord intersection graph is bipartite and L = |chords| -
 * maximum matching (Konig). We compute the maximum independent set with a
 * Karp-Sipser + Pothen-Fan matching, cut along those chords, then resolve every remaining reflex
 * point with one straight cut that stops at the first boundary or existing cut.
 */
final class OptimalPartitioner {

    /** Statistics of the last run (for the report / experiments). */
    static int lastReflex, lastHChords, lastVChords, lastEdges, lastMatching, lastChosen, lastPhases;

    static IntList partition(SpatialMap m, boolean useMatching) {
        final int W = m.W, H = m.H, px = m.px, py = m.py, W1 = W + 1;
        final byte[] lab = m.cell;

        // ---------- 1. open edges --------------------------------------------------
        final boolean[] hOpen = new boolean[(H + 1) * W];
        for (int Y = 1; Y < H; Y++) {
            if (Y % py == 0) continue;               // parent-block boundary
            int a = (Y - 1) * W, b = Y * W;
            for (int X = 0; X < W; X++) hOpen[b + X] = lab[a + X] == lab[b + X];
        }
        final boolean[] vOpen = new boolean[H * W1];
        for (int y = 0; y < H; y++) {
            int row = y * W, e = y * W1;
            for (int X = 1, c = 1; X < W; X++, c++) {
                if (c == px) { c = 0; continue; }    // parent-block boundary
                vOpen[e + X] = lab[row + X - 1] == lab[row + X];
            }
        }

        // ---------- 2. classify lattice points (before any cut) --------------------
        // pflag[point] bits: 1 = reflex, 2 = its horizontal open edge goes right,
        //                    4 = its vertical open edge goes up, 8 = full (inside a region)
        final byte[] pflag = new byte[(H + 1) * W1];
        int reflexCount = 0;
        for (int Y = 1; Y < H; Y++) {
            int hb = Y * W, vb = Y * W1, vd = (Y - 1) * W1;
            for (int X = 1; X < W; X++) {
                boolean l = hOpen[hb + X - 1], r = hOpen[hb + X];
                boolean d = vOpen[vd + X], u = vOpen[vb + X];
                if (l != r && u != d) {
                    pflag[vb + X] = (byte) (1 | (r ? 2 : 0) | (u ? 4 : 0));
                    reflexCount++;
                } else if (l && r && u && d) {
                    pflag[vb + X] = 8;
                }
            }
        }

        // ---------- 3. chords ------------------------------------------------------
        IntList hc = new IntList(64);   // triples: Y, X1, X2
        for (int Y = 1; Y < H; Y++) {
            int hb = Y * W;
            int X = 0;
            while (X < W) {
                if (!hOpen[hb + X]) { X++; continue; }
                int s = X, e = X + 1;
                int pb = Y * W1;
                while (e < W && pflag[pb + e] == 8) e++;
                if ((pflag[pb + s] & 1) != 0 && (pflag[pb + e] & 1) != 0) {
                    hc.add(Y); hc.add(s); hc.add(e);
                }
                X = e;
            }
        }
        IntList vc = new IntList(64);   // triples: X, Y1, Y2
        for (int X = 1; X < W; X++) {
            int Y = 0;
            while (Y < H) {
                if (!vOpen[Y * W1 + X]) { Y++; continue; }
                int s = Y, e = Y + 1;
                while (e < H && pflag[e * W1 + X] == 8) e++;
                if ((pflag[s * W1 + X] & 1) != 0 && (pflag[e * W1 + X] & 1) != 0) {
                    vc.add(X); vc.add(s); vc.add(e);
                }
                Y = e;
            }
        }
        final int nh = hc.size / 3, nv = vc.size / 3;
        boolean[] selH = new boolean[nh], selV = new boolean[nv];
        lastReflex = reflexCount; lastHChords = nh; lastVChords = nv; lastEdges = 0; lastMatching = 0;

        // ---------- 4. maximum set of non-intersecting chords -----------------------
        if (nh == 0 || nv == 0) {
            Arrays.fill(selH, true);
            Arrays.fill(selV, true);
        } else {
            // vertical chord covering each lattice point (endpoints included)
            int[] pointV = new int[(H + 1) * W1];
            Arrays.fill(pointV, -1);
            for (int j = 0; j < nv; j++) {
                int X = vc.a[3 * j], y1 = vc.a[3 * j + 1], y2 = vc.a[3 * j + 2];
                for (int Y = y1; Y <= y2; Y++) pointV[Y * W1 + X] = j;
            }
            // bipartite intersection graph in CSR form (left = horizontal chords)
            int[] off = new int[nh + 1];
            for (int i = 0; i < nh; i++) {
                int base = hc.a[3 * i] * W1, x1 = hc.a[3 * i + 1], x2 = hc.a[3 * i + 2], c = 0;
                for (int X = x1; X <= x2; X++) if (pointV[base + X] >= 0) c++;
                off[i + 1] = off[i] + c;
            }
            int E = off[nh];
            int[] adj = new int[E];
            for (int i = 0, k = 0; i < nh; i++) {
                int base = hc.a[3 * i] * W1, x1 = hc.a[3 * i + 1], x2 = hc.a[3 * i + 2];
                for (int X = x1; X <= x2; X++) { int v = pointV[base + X]; if (v >= 0) adj[k++] = v; }
            }
            pointV = null;
            lastEdges = E;
            if (useMatching) {
                maxIndependentSet(nh, nv, off, adj, selH, selV);
            } else {
                // ablation: keep every horizontal chord, add vertical chords that cross none
                Arrays.fill(selH, true);
                boolean[] hit = new boolean[nv];
                for (int k = 0; k < E; k++) hit[adj[k]] = true;
                for (int j = 0; j < nv; j++) selV[j] = !hit[j];
            }
        }

        // ---------- 5. cut along the chosen chords ---------------------------------
        int chosen = 0;
        for (int i = 0; i < nh; i++) {
            if (!selH[i]) continue;
            chosen++;
            int base = hc.a[3 * i] * W, x1 = hc.a[3 * i + 1], x2 = hc.a[3 * i + 2];
            for (int X = x1; X < x2; X++) hOpen[base + X] = false;
        }
        for (int j = 0; j < nv; j++) {
            if (!selV[j]) continue;
            chosen++;
            int X = vc.a[3 * j], y1 = vc.a[3 * j + 1], y2 = vc.a[3 * j + 2];
            for (int Y = y1; Y < y2; Y++) vOpen[Y * W1 + X] = false;
        }
        lastChosen = chosen;

        // ---------- 6. resolve remaining reflex points with one straight cut -------
        for (int Y = 1; Y < H; Y++) {
            for (int X = 1; X < W; X++) {
                int f = pflag[Y * W1 + X];
                if ((f & 1) == 0) continue;
                boolean r = (f & 2) != 0, u = (f & 4) != 0;
                int hE = r ? Y * W + X : Y * W + X - 1;
                int vE = u ? Y * W1 + X : (Y - 1) * W1 + X;
                if (!hOpen[hE] || !vOpen[vE]) continue;  // already resolved by a cut
                if (u) {
                    vOpen[vE] = false;
                    int y = Y + 1;
                    while (y < H) {                      // stop at boundary or an existing cut
                        int up = y * W1 + X;
                        if (!(vOpen[up] && hOpen[y * W + X - 1] && hOpen[y * W + X])) break;
                        vOpen[up] = false;
                        y++;
                    }
                } else {
                    vOpen[vE] = false;
                    int y = Y - 1;
                    while (y > 0) {
                        int dn = (y - 1) * W1 + X;
                        if (!(vOpen[dn] && hOpen[y * W + X - 1] && hOpen[y * W + X])) break;
                        vOpen[dn] = false;
                        y--;
                    }
                }
            }
        }

        // ---------- 7. read the rectangles off the cut grid ------------------------
        // A cell is the minimum corner of its rectangle iff its left and bottom edges are closed.
        int count = 0;
        for (int y = 0; y < H; y++) {
            int vb = y * W1, hb = y * W;
            for (int x = 0; x < W; x++) if (!vOpen[vb + x] && !hOpen[hb + x]) count++;
        }
        IntList out = new IntList(5 * count);
        for (int y = 0; y < H; y++) {
            int vb = y * W1, hb = y * W;
            for (int x = 0; x < W; x++) {
                if (vOpen[vb + x] || hOpen[hb + x]) continue;
                int w = 1;
                while (x + w < W && vOpen[vb + x + w]) w++;
                int h = 1;
                while (y + h < H && hOpen[(y + h) * W + x]) h++;
                out.addRect(x, y, w, h, lab[hb + x]);
            }
        }
        return out;
    }

    /**
     * Safety deadline (System.nanoTime value). If matching is still running at
     * this moment it stops early; Konig's construction below still returns an
     * independent set (every neighbour of a selected left vertex is visited),
     * so the partition stays valid, only possibly not minimal. Never reached on
     * the public tests.
     */
    static long deadline = Long.MAX_VALUE;
    static boolean hitDeadline;

    /**
     * Maximum matching = Karp-Sipser warm start + Pothen-Fan augmentation
     * (multi-source DFS with lookahead and alternating scan direction), then
     * Konig's construction: with Z = vertices reachable from free left vertices
     * by alternating paths, the minimum vertex cover is (L \ Z) u (R n Z) and
     * its complement (L n Z) u (R \ Z) is a maximum independent set.
     */
    static void maxIndependentSet(int nh, int nv, int[] off, int[] adj, boolean[] selH, boolean[] selV) {
        int[] matchL = new int[nh], matchR = new int[nv];
        Arrays.fill(matchL, -1);
        Arrays.fill(matchR, -1);
        int matched = karpSipser(nh, nv, off, adj, matchL, matchR);
        matched += pothenFan(nh, nv, off, adj, matchL, matchR);
        lastMatching = matched;

        // Konig: alternating BFS from free left vertices
        boolean[] visL = new boolean[nh], visR = new boolean[nv];
        int[] queue = new int[nh];
        int qh = 0, qt = 0;
        for (int u = 0; u < nh; u++) if (matchL[u] < 0) { visL[u] = true; queue[qt++] = u; }
        while (qh < qt) {
            int u = queue[qh++];
            for (int k = off[u]; k < off[u + 1]; k++) {
                int v = adj[k];
                if (visR[v]) continue;
                visR[v] = true;
                int w = matchR[v];
                if (w >= 0 && !visL[w]) { visL[w] = true; queue[qt++] = w; }
            }
        }
        for (int i = 0; i < nh; i++) selH[i] = visL[i];
        for (int j = 0; j < nv; j++) selV[j] = !visR[j];
    }

    /**
     * Pothen-Fan (PF+): each phase runs one DFS from every free left vertex;
     * right vertices are visited at most once per phase, so the paths found in
     * a phase are vertex-disjoint. "Lookahead" first checks a vertex's
     * neighbours for a free right vertex (a matched right vertex never becomes
     * free again, so the lookahead pointer is never reset). The scan direction
     * alternates between phases ("fairness"). A phase with no augmentation
     * proves there is no augmenting path, so the matching is maximum (Berge).
     * Iterative DFS: no recursion, no stack overflow on long paths.
     */
    private static int pothenFan(int nh, int nv, int[] off, int[] adj, int[] matchL, int[] matchR) {
        int[] look = new int[nh];
        System.arraycopy(off, 0, look, 0, nh);
        int[] it = new int[nh], vis = new int[nv], su = new int[nh + 1], sv = new int[nh + 1];
        int phase = 0, total = 0;
        hitDeadline = false;
        while (true) {
            if (System.nanoTime() > deadline) { hitDeadline = true; break; }
            phase++;
            boolean fwd = (phase & 1) == 1;
            int aug = 0;
            for (int root = 0; root < nh; root++) {
                if (matchL[root] >= 0) continue;
                if ((root & 1023) == 0 && System.nanoTime() > deadline) { hitDeadline = true; break; }
                int sp = 1;
                su[0] = root;
                it[root] = fwd ? off[root] : off[root + 1] - 1;
                while (sp > 0) {
                    int u = su[sp - 1];
                    int freeV = -1;                                  // lookahead
                    while (look[u] < off[u + 1]) {
                        int v = adj[look[u]++];
                        if (matchR[v] < 0) { freeV = v; break; }
                    }
                    if (freeV >= 0) {                                // augment along the stack
                        sv[sp - 1] = freeV;
                        for (int t = sp - 1; t >= 0; t--) {
                            int uu = su[t], vv = sv[t];
                            matchL[uu] = vv;
                            matchR[vv] = uu;
                        }
                        aug++;
                        break;
                    }
                    boolean pushed = false;                          // DFS step
                    if (fwd) {
                        int end = off[u + 1];
                        while (it[u] < end) {
                            int v = adj[it[u]++];
                            if (vis[v] == phase) continue;
                            vis[v] = phase;
                            int w = matchR[v];
                            sv[sp - 1] = v; su[sp++] = w; it[w] = off[w];
                            pushed = true;
                            break;
                        }
                    } else {
                        int beg = off[u];
                        while (it[u] >= beg) {
                            int v = adj[it[u]--];
                            if (vis[v] == phase) continue;
                            vis[v] = phase;
                            int w = matchR[v];
                            sv[sp - 1] = v; su[sp++] = w; it[w] = off[w + 1] - 1;
                            pushed = true;
                            break;
                        }
                    }
                    if (!pushed) sp--;
                }
            }
            total += aug;
            if (aug == 0 || hitDeadline) break;
        }
        lastPhases = phase;
        return total;
    }

    /**
     * Karp-Sipser initial matching. While some unmatched vertex has exactly one
     * unmatched neighbour, matching that edge never hurts (it is in some maximum
     * matching); otherwise match an arbitrary edge. On the sparse, path-like
     * chord graphs produced by maps this leaves very few augmentations for
     * Pothen-Fan. Vertices: left u -> u, right v -> nh + v.
     */
    private static int karpSipser(int nh, int nv, int[] off, int[] adj, int[] matchL, int[] matchR) {
        final int E = off[nh], n = nh + nv;
        int[] roff = new int[nv + 1];
        for (int k = 0; k < E; k++) roff[adj[k] + 1]++;
        for (int v = 0; v < nv; v++) roff[v + 1] += roff[v];
        int[] radj = new int[E], fill = new int[nv];
        System.arraycopy(roff, 0, fill, 0, nv);
        for (int u = 0; u < nh; u++) for (int k = off[u]; k < off[u + 1]; k++) radj[fill[adj[k]]++] = u;
        fill = null;

        int[] deg = new int[n];                       // number of still-unmatched neighbours
        for (int u = 0; u < nh; u++) deg[u] = off[u + 1] - off[u];
        for (int v = 0; v < nv; v++) deg[nh + v] = roff[v + 1] - roff[v];
        IntList ones = new IntList(1024);
        for (int x = 0; x < n; x++) if (deg[x] == 1) ones.add(x);

        int matched = 0, scan = 0;
        while (true) {
            int x = -1;
            while (ones.size > 0) {
                int c = ones.a[--ones.size];
                boolean cm = c < nh ? matchL[c] >= 0 : matchR[c - nh] >= 0;
                if (!cm && deg[c] == 1) { x = c; break; }
            }
            if (x < 0) {
                while (scan < n && (deg[scan] == 0 || (scan < nh ? matchL[scan] >= 0 : matchR[scan - nh] >= 0))) scan++;
                if (scan == n) break;
                x = scan;
            }
            int y = -1;                               // an unmatched neighbour of x
            if (x < nh) {
                for (int k = off[x]; k < off[x + 1]; k++) if (matchR[adj[k]] < 0) { y = nh + adj[k]; break; }
            } else {
                int v = x - nh;
                for (int k = roff[v]; k < roff[v + 1]; k++) if (matchL[radj[k]] < 0) { y = radj[k]; break; }
            }
            if (y < 0) { deg[x] = 0; continue; }      // defensive; cannot happen when deg[x] > 0
            int u = x < nh ? x : y, v = (x < nh ? y : x) - nh;
            matchL[u] = v;
            matchR[v] = u;
            matched++;
            for (int k = off[u]; k < off[u + 1]; k++) {        // neighbours of u lose one option
                int w = adj[k];
                if (matchR[w] < 0 && --deg[nh + w] == 1) ones.add(nh + w);
            }
            for (int k = roff[v]; k < roff[v + 1]; k++) {      // neighbours of v lose one option
                int w = radj[k];
                if (matchL[w] < 0 && --deg[w] == 1) ones.add(w);
            }
        }
        return matched;
    }
}
