# Spatial Block Compression - Algorithm Analysis

## 1. Final Algorithm

The submitted compressor (`java Main`) computes a **minimum** partition of every map into label-uniform rectangles that never cross a parent-region boundary. It is based on the classic theorem on partitioning rectilinear polygons (Lipski et al. 1979; Ferrari, Sankar & Sklansky 1979; Ohtsuki 1982):

> For a rectilinear region with **R** reflex (concave) corners, **C** connected components and **H** holes, the minimum number of rectangles is **R − L + C − H**, where **L** is the largest number of pairwise non-intersecting *chords* (axis-parallel segments inside the region that join two reflex corners).

Every reflex corner has to be cut at least once. A chord cuts two reflex corners with one cut, so the more disjoint chords we use, the fewer rectangles we get. Horizontal chords can only intersect vertical chords, so the chord intersection graph is **bipartite**. Its maximum independent set therefore follows from a maximum matching by König's theorem.

**Coordinate convention.** Cell `(x, y)` is character `x` of grid line `y`, so the first grid line is `y = 0`. We checked this against `tests/0.out`: with the opposite order, the record `0,0,4,2,sea` would cover `B` (land) cells.

**Pipeline (class `OptimalPartitioner`):**

1. **Open edges.** For every unit edge between two neighbouring cells we store whether it is *open*: the two cells have the same label **and** lie in the same parent block. A closed edge is a region boundary. Parent boundaries are simply always closed, so all parent blocks are handled in a single pass.
2. **Classify lattice points.** We look at each lattice point (the corner shared by 4 cells):
   - *reflex*: exactly one open edge horizontally and exactly one vertically, which means 3 of the 4 cells form one region;
   - *full*: all 4 edges are open (the point is strictly inside a region).
3. **Find chords.** We scan every horizontal grid line for maximal runs of open edges whose inner points are all *full*. A run whose two end points are both reflex is a horizontal chord. Vertical chords are found the same way.
4. **Choose the maximum set of non-crossing chords.**
   - Build the bipartite graph (horizontal chord ↔ vertical chord when they share a lattice point, endpoints included).
   - Compute a maximum matching: a **Karp–Sipser** greedy warm start, then **Pothen–Fan** augmenting-path phases.
   - Use **König's construction** to get the maximum independent set: Z = vertices reachable from free left vertices by alternating paths; the chosen chords are (Left ∩ Z) ∪ (Right \ Z).
5. **Cut along every chosen chord.** A cut closes the edges it runs along.
6. **Resolve remaining reflex points.** Every reflex point that still has no cut on one of its open edges gets one straight vertical cut. The cut stops at the first boundary or at the first existing cut.
7. **Read rectangles.** After all cuts, each face is a rectangle. A cell is the minimum corner of its rectangle exactly when its left and bottom edges are closed. From that cell we walk right and up along open edges to get the width and height, and output `x,y,width,height,name`.

**Safety net.** If matching ever runs longer than 2.5 s after `main` starts, it stops. The partial matching still gives a valid independent set (step 4 never selects two crossing chords), so the output is still correct, just possibly a few regions above the minimum. This never happens on the public tests. On our hardest synthetic map, forcing a 0 ms budget gave 164,680 regions instead of 164,658 (+0.013 %).

**Worked example (`1.in`, 4×4, one parent).** The grid has R = 7 reflex points, 3 horizontal chords and 1 vertical chord. The intersection graph has 2 edges and a maximum matching of size 1, so L = 4 − 1 = 3. Our output has 9 rectangles. An exhaustive search (`SelfTest.bruteForce`) confirms that 9 is the minimum.

## 2. Data Structures

All large structures are flat primitive arrays, with no objects per cell, which keeps memory low and the code cache-friendly.

| Structure | Type / size | Purpose |
|---|---|---|
| `SpatialMap.cell` | `byte[W·H]` | label index per cell (tags with the same name share one index) |
| `hOpen` | `boolean[(H+1)·W]` | horizontal unit edges; `false` = boundary or cut |
| `vOpen` | `boolean[H·(W+1)]` | vertical unit edges |
| `pflag` | `byte[(H+1)·(W+1)]` | per lattice point: reflex bit, direction bits, full bit |
| chord lists | `IntList` (3 ints per chord) | `(line, start, end)` for horizontal and vertical chords |
| `pointV` | `int[(H+1)·(W+1)]` | id of the vertical chord through each lattice point (used to build the graph) |
| `off`, `adj` | CSR arrays | bipartite intersection graph (left = horizontal chords) |
| `radj`, `deg` | CSR + `int[]` | reverse adjacency and residual degrees for Karp–Sipser |
| `matchL`, `matchR`, `look`, `it`, `vis`, stacks | `int[]` | Pothen–Fan state; the DFS is iterative (no recursion, no stack overflow) |
| output | `IntList` (5 ints per region), exact size | `x, y, w, h, label`, written through one reused byte buffer |

`IntList` is a small growable `int[]` that avoids boxing. Input is read in one block, and output is written through a 64 KiB byte buffer instead of `println`.

## 3. Correctness Reasoning

**Validity (every output is a legal partition).**

- *Every cell is covered exactly once.* Each cell belongs to exactly one face of the grid of open edges. Step 7 emits each face once, from its unique bottom-left cell.
- *Each region has one label and lies in one parent.* An open edge only joins cells with the same label in the same parent block. Cuts only close edges, never open them. So a face cannot mix labels or cross a parent boundary.
- *Each face is a rectangle.* A face can only fail to be a rectangle at a corner where it is concave, which is a reflex point. After step 6, every reflex point has a cut on one of its open edges. No cut ends dangling inside a region:
  - chords end at reflex points;
  - extension cuts stop only at a boundary or an existing cut;
  - chosen chords never cross, and extensions stop before crossing.

  Every point therefore has a straight, T or boundary configuration, never an L-shaped concave one. A face with no concave corner and no hole is a rectangle (a hole would create concave corners on its border).
- *Output format.* We print zero-based integer coordinates and positive sizes, and use the mapped name of each tag.

**Optimality.** Step 4 finds the true maximum L, because a maximum matching plus König gives a maximum independent set in a bipartite graph. Each chosen chord resolves two reflex points with one cut, and every other reflex point costs one cut. By Euler's formula the result has C − H + (R − L) faces, which is the theorem's lower bound.

**Evidence.**

- `java SelfTest` generated about 14,000 random maps of up to 36 cells (random labels, random parent sizes, holes, pinches). For every map, our region count equals the exhaustive minimum, and the output passes the validator.
- 400–500 random maps up to 96×96 were checked for validity, and on each one the optimal algorithm never used more regions than any greedy baseline.
- `Validator` independently checks every public output.
- Edge cases also pass: 1×1, 4096×1, 1×4096, 1×1 parents, CRLF line endings, a missing blank line, two tags with the same name, and unmapped tags.

## 4. Time Complexity

Let N = W·H be the number of cells (N ≤ 4,194,304).

| Step | Cost | Reason |
|---|---|---|
| Parse + open edges + point flags | O(N) | constant work per cell, edge and lattice point |
| Chord scan | O(N) | every edge on a grid line is visited once |
| Graph build | O(N) | number of chords V ≤ N; edges E ≤ number of lattice points ≈ N, because each lattice point lies on at most one horizontal and one vertical chord |
| Karp–Sipser | O(V + E) | each vertex and edge is processed a constant number of times |
| Pothen–Fan | O(V·E) worst case; one phase is O(V + E) | in practice it needs very few phases (3 on `7.in`) |
| König, cuts, extensions, read-out | O(N) | every edge is cut at most once, and every extension step cuts an edge |
| Output | O(number of regions) ≤ O(N) | |

The total is **O(N + T_match)**. On map-like inputs T_match is close to linear. The theoretical worst case of the matching is super-linear: O(N²) for Pothen–Fan, O(N^1.5) for Hopcroft–Karp. That is why the 2.5 s safety budget caps it, which keeps the program inside the 5 s limit on any legal input.

**Measured.** `7.in` (4.19 M cells) takes 372 ms of wall time including JVM start-up, and 129 ms in-process once warm. Synthetic worst cases of 4.19 M cells all finish in 0.4–2.1 s (see section 6).

## 5. Space Complexity

**O(N).**

- Byte arrays: input text, `cell`, `hOpen`, `vOpen` and `pflag` are about 5N bytes, roughly 21 MB at maximum size.
- Integer arrays: `pointV` (about N ints), the CSR graph and Karp–Sipser arrays (≤ about 3E + 6V ints), and the output (5 ints per region, allocated with the exact size after a counting pass). In the worst case these add up to a few tens of MB.
- Measured: every 4.19 M-cell synthetic map, including one with 4.19 M one-cell regions, runs correctly with `-Xmx128m`.

## 6. Alternative Approaches Considered

All of these variants are in the code and can be selected with `java Main --algo=<name>`, so the experiments can be reproduced with `java Grader ../tests --algo=<name>`.

| Variant | Idea | Total regions (1–8) | Total wall ms |
|---|---|---:|---:|
| `rows` | one region per same-label run in each row | 588,997 | 410 |
| `greedycol` | scan-line greedy, grow up then right | 350,867 | 421 |
| `greedy` | scan-line greedy, grow right then up (**same counts as BaselineBasicCompression: 11 / 20 / 294**) | 350,293 | 450 |
| `chordgreedy` | our pipeline, but keep all horizontal chords plus the vertical chords that cross none (no matching) | 349,014 | 614 |
| **`optimal` (final)** | chords + maximum independent set via matching | **346,244** | 704 |

**Matching algorithm.** We first used Hopcroft–Karp with a simple greedy warm start. On stress maps it was too slow: about 17 s on a 2048×2048 map with a diagonal "pinched holes" pattern, and 4.9 s on 2048×2048 sparse noise inside a single parent. We then tried two changes:

- adding a **Karp–Sipser** warm start (it matches degree-1 vertices first, which is always safe) cut the pinched-holes case to 0.43 s;
- replacing Hopcroft–Karp with **Pothen–Fan** (DFS with look-ahead and alternating scan direction) cut matching time on the sparse-noise map from 4.9 s to 1.5 s, on a 1024×4096 sparse map from 1.9 s to 0.25 s, and on `7.in` from 50–150 ms to 15 ms.

Both versions return identical region counts, because both reach a maximum matching.

**Other speed-ups.**

- Replacing per-point helper calls with a precomputed `pflag` byte array brought `7.in` from 451 ms to 347–372 ms of wall time.
- Allocating the output exactly, after a counting pass, avoids array doubling and lowers peak memory.

**Stress results with the final program** (4.19 M cells each, single parent unless noted; all valid):

| Map | Wall ms | Regions |
|---|---:|---:|
| random 6 labels, 2048² | 471 | 3,117,182 |
| random 2 labels, 4096×1024 | 785–875 | 1,784,459 |
| checkerboard, 4096×1024 | 434 | 4,194,304 |
| single label, 1×1 parents, 2048² | 436 | 4,194,304 |
| 3×3 grid of holes, 2048² | 616 | 932,979 |
| diagonal pinched holes, 2048² | 440–510 | 1,049,091 |
| 2 % sparse noise, 2048² | 1,892–2,097 | 164,658 |
| 5 % sparse noise, 1024×4096 | 871 | 389,423 |

**Not adopted.**

- Running the matching separately for each parent block: the results would be identical, but it adds code, and the global CSR graph is already linear-size.
- Choosing the extension direction in step 6 cleverly: it cannot change the region count, which is fixed by R − L + C − H.

## 7. Public Benchmark Results

The table below was produced by `java Grader ../tests --repeat=7` on a 2-vCPU Linux VM with OpenJDK 21. Wall time is the median of 7 separate `java Main < N.in` runs and includes JVM start-up and I/O. Core time is the in-process parse + partition + write once warm. Ratio = regions / cells.

| Test | Size | Parent | Cells | Regions | Ratio | Valid | Wall ms | Core ms |
|---|---|---|---:|---:|---:|---|---:|---:|
| 0.in (example) | 4×4 | 4×4 | 16 | 4 | 0.250000 | yes | 38 | 0.0 |
| 1.in | 4×4 | 4×4 | 16 | 9 | 0.562500 | yes | 36 | 0.1 |
| 2.in | 24×16 | 8×8 | 384 | 18 | 0.046875 | yes | 36 | 0.1 |
| 3.in | 32×16 | 16×16 | 512 | 18 | 0.035156 | yes | 36 | 0.2 |
| 4.in | 64×48 | 16×16 | 3,072 | 294 | 0.095703 | yes | 38 | 0.8 |
| 5.in | 64×64 | 16×16 | 4,096 | 272 | 0.066406 | yes | 39 | 0.6 |
| 6.in | 512×512 | 16×16 | 262,144 | 37,129 | 0.141636 | yes | 91 | 20.9 |
| 7.in | 2048×2048 | 32×32 | 4,194,304 | 307,876 | 0.073403 | yes | 372 | 129.1 |
| 8.in | 120×72 | 24×9 | 8,640 | 628 | 0.072685 | yes | 56 | 0.3 |

**Graded tests 1–8:** 8/8 passed, 346,244 regions for 4,473,168 cells (overall ratio 0.077405), total wall time 704 ms.

**Internal statistics:**

| Test | Reflex R | H-chords | V-chords | Graph edges | Max matching | Chosen chords L | Regions |
|---|---:|---:|---:|---:|---:|---:|---:|
| 1.in | 7 | 3 | 1 | 2 | 1 | 3 | 9 |
| 3.in | 14 | 4 | 4 | 4 | 2 | 6 | 18 |
| 4.in | 93 | 0 | 0 | 0 | 0 | 0 | 294 |
| 5.in | 272 | 16 | 48 | 32 | 16 | 48 | 272 |
| 6.in | 50,152 | 21,751 | 21,755 | 41,447 | 21,091 | 22,415 | 37,129 |
| 7.in | 442,358 | 184,510 | 184,459 | 747,538 | 178,500 | 190,469 | 307,876 |
| 8.in | 464 | 31 | 79 | 20 | 14 | 96 | 628 |

**Comparison with BaselineBasicCompression:**

| Test | Baseline | Ours |
|---|---:|---:|
| 1.in | 11 | **9** |
| 3.in | 20 | **18** |
| 4.in | 294 | 294 (tie) |

**Difference on `1.in`.** The grid, with the first line as y = 0, is:

```
y=0  BBAB      A = sea, B = land
y=1  AAAA
y=2  BABB
y=3  AAAB
```

The baseline scans cells in order. At cell (2,0) it grows a 1×2 sea block `2,0,1,2,sea` upward. That block cuts the full sea row y = 1 into three pieces: `0,1,2,1`, `2,0,1,2` and `3,1,1,1`. At (1,2) it again grows `1,2,1,2,sea` upward, which splits row y = 3 into `0,3,1,1`, `1,2,1,2` and `2,3,1,1`.

Our algorithm finds three horizontal chords, each one unit long: on grid line Y = 1 for x ∈ [2,3], on Y = 2 for x ∈ [1,2] and on Y = 3 for x ∈ [1,2]. Each of them resolves two reflex points with a single cut. The only vertical chord crosses two of them, so the maximum matching has size 1 and the algorithm keeps all three horizontal chords (L = 3).

Those cuts detach the sea cells (2,0) and (1,2) from their neighbours above, instead of growing them upward as the baseline does. As a result, the whole row y = 1 stays a single region `0,1,4,1,sea`, and y = 3 needs only `0,3,3,1,sea` plus `1,2,1,1,sea`. The land column `3,2,1,2,land` also replaces the baseline's `2,2,2,1` + `3,3,1,1`. The result is 9 regions instead of 11, and exhaustive search confirms 9 is the minimum.

**Difference on `3.in`.** The same thing happens: the baseline grows `8,0,4,8,sea` and `4,8,4,8,sea` vertically. That splits the long sea strips `0,4,16,4` and `0,12,12,4`, which our algorithm keeps whole.

**Tie on `4.in`.** This map has 93 reflex points but no chord at all: no two reflex points can see each other through the inside of a region. So L = 0, and every reflex point costs exactly one cut whatever the strategy. The baseline's greedy cuts happen to resolve each reflex point once, so it also reaches the minimum R + C − H = 294.

## 8. Compression vs Speed Trade-off

On the public suite, the optimal algorithm produces **1.16 % fewer regions** than the baseline greedy (346,244 vs 350,293) and is the best possible result. In exchange it costs about **250 ms more wall time** in total, almost all of it on `7.in` (372 ms vs 148 ms).

The extra time comes from:

- extra O(N) passes (point flags, chord scan, chord graph);
- the matching;
- the JIT warming up these extra loops in a short-lived JVM.

We chose the optimal algorithm because:

- the hidden ranking scores compression and speed separately with equal weight;
- an optimal partition can only tie for first place in compression, never lose;
- the extra time is small compared with the 5 s limit and with JVM start-up, which every group pays.

Meanwhile:

- Correctness comes first, because a single failed hidden test removes all 30 performance points. Every design decision therefore keeps the output valid, including the deadline fallback.
- The `chordgreedy` variant is a middle ground (≈ 0.4 % fewer regions than greedy, ≈ 90 ms faster than optimal on the public suite) that we keep only for experiments.

## 9. AI Usage and Verification

*(The group should edit this section to describe its own use of AI.)*

**How AI was used.** We used an AI assistant (Claude, by Anthropic) to:

- summarise the assignment;
- suggest that minimum rectangle partition is the classic chord / bipartite-matching problem;
- draft the Java code (parser, `OptimalPartitioner`, baselines, `Validator`, `Grader`, `SelfTest`) and an outline of this report;
- propose replacing Hopcroft–Karp with Karp–Sipser + Pothen–Fan once the stress tests exposed slow cases.

**How we verified the AI's suggestions.**

1. **Independent validator.** `Validator` re-parses the map and checks every record: fields, bounds, a single parent, label match, no overlap, no gap. All public outputs pass.
2. **Exhaustive optimality check.** `SelfTest` compares our region count with a brute-force minimum on about 14,000 random small maps (several seeds), including holes, pinched corners and different parent sizes. There was no mismatch.
3. **Cross-checks.** The optimal algorithm never uses more regions than any greedy variant on 400–500 random medium maps. `greedy` reproduces exactly the baseline counts given in the statement (11, 20, 294).
4. **Hand trace.** We traced `1.in` by hand (section 7) and confirmed the coordinate convention against `tests/0.out`.
5. **Stress and limits.** Synthetic 4.19 M-cell worst cases were run under the 5 s limit and with `-Xmx128m`. This is how the slow Hopcroft–Karp cases were discovered and fixed. The fallback path (`--budget=0`) was tested and still produces valid output.
6. **Submission rules.** We checked that `javac *.java` and `java Main` work from `solution/`, that only the standard library is used, and that the sources total much less than 1 MiB.

## 10. Conclusion

We reduce the problem to choosing the maximum number of non-crossing chords between reflex corners. That choice is a maximum independent set in a bipartite graph, which a matching solves exactly. The compressor therefore outputs a **provably minimal** number of rectangles for every map and every parent size, while staying near-linear in practice: 372 ms for the largest public map, including JVM start-up.

On the public tests it passes 8/8, beats the baseline on 1.in (9 vs 11) and 3.in (18 vs 20), and ties on 4.in, where no chords exist.

The main limitation is the theoretical worst case of the matching step, which we bound with a time budget that keeps the output valid. Possible improvements:

- run the matching per parent block, or in parallel, on very large single-parent maps;
- reduce JVM warm-up cost with fewer passes over the grid.
