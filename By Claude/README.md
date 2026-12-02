# CSE201 – Spatial Block Compression

## Group members

| Name | Student ID | Contribution |
|---|---|---|
| _Member 1_ | _ID_ | _e.g. algorithm design, OptimalPartitioner_ |
| _Member 2_ | _ID_ | _e.g. validator, grader, experiments_ |
| _Member 3_ | _ID_ | _e.g. report, self-tests, presentation_ |

## Requirements

- Java 8 or newer (tested with OpenJDK 21). Only the standard library is used.
- No configuration, external files or JVM flags are needed.

## Build

Run from this `solution/` folder:

```bash
javac *.java
```

## Compressor

The compressor reads one map from standard input and writes one region per line (`x,y,width,height,label`) to standard output:

```bash
java Main < ../tests/1.in > 1.out
```

For experiments only, you can pick an algorithm and a matching time budget (both are optional, and the defaults are what gets graded):

```bash
java Main --algo=optimal     < ../tests/7.in   # default: minimum number of rectangles
java Main --algo=greedy      < ../tests/7.in   # scan-line greedy (same counts as BaselineBasicCompression)
java Main --algo=greedycol   < ../tests/7.in   # greedy, grows up first
java Main --algo=chordgreedy < ../tests/7.in   # chords without matching
java Main --algo=rows        < ../tests/7.in   # one region per row run
java Main --budget=2500      < ../tests/7.in   # matching time budget in ms
```

## Validator

```bash
java Validator ../tests/1.in 1.out
```

The validator prints `VALID` or `INVALID`, the region count and the compression ratio (regions / cells), followed by up to 20 error messages. The exit code is `0` when the output is valid and `1` otherwise.

It checks that every record:

- has 5 fields with integer coordinates and positive sizes;
- lies inside the model and inside one parent region;
- uses a known label name, and covers only cells with that label.

It also checks that every cell is covered exactly once (no gaps, no overlaps).

## Grader (correctness, compression ratio, runtime)

```bash
java Grader ../tests                  # optimal algorithm, median of 3 runs
java Grader ../tests --repeat=7       # more runs per test
java Grader ../tests --algo=greedy    # compare another algorithm
```

The grader runs each `N.in` as a separate `java Main` process, the same way it is graded, so the wall time includes JVM start-up and I/O. It validates each output and prints a Markdown table of size, parent, cells, regions, ratio, validity, wall ms and in-process core ms. The last line gives totals for the graded tests 1–8.

## Self-test (optimality check)

```bash
java SelfTest 5000 1      # trials, random seed
```

- Small random maps (up to 36 cells): checks that the optimal region count equals an exhaustive-search minimum and that the output passes `Validator`.
- Medium random maps: checks that every algorithm is valid and that the optimal one never loses to a greedy one.

## Files

| File | Purpose |
|---|---|
| `Main.java` | entry point, algorithm selection, fast output |
| `SpatialMap.java` | input parser (header, tag→name mapping, grid) |
| `OptimalPartitioner.java` | final algorithm: reflex points, chords, Karp–Sipser + Pothen–Fan matching, König, cuts |
| `BaselinePartitioners.java` | greedy / row baselines used in experiments |
| `IntList.java` | growable `int[]` |
| `Validator.java` | independent output checker |
| `Grader.java` | runs all tests, validates, times |
| `SelfTest.java` | randomised brute-force optimality test |
| `analysis.md` | algorithm analysis report |
