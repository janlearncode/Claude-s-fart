import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;

/**
 * Grading tool: runs the compressor as a separate process (exactly like
 * "java Main < N.in"), measures wall-clock time including JVM startup and I/O,
 * validates the output with Validator, and prints a Markdown table.
 *
 *   java Grader [testsDir=../tests] [--algo=optimal] [--repeat=3]
 *
 * The "core ms" column is an in-process measurement of parse + partition +
 * write (to a null stream), i.e. without JVM startup.
 */
public class Grader {

    public static void main(String[] args) throws Exception {
        String dir = "../tests", algo = "optimal";
        int repeat = 3;
        for (String a : args) {
            if (a.startsWith("--algo=")) algo = a.substring(7);
            else if (a.startsWith("--repeat=")) repeat = Integer.parseInt(a.substring(9));
            else dir = a;
        }
        File[] files = new File(dir).listFiles((d, name) -> name.endsWith(".in"));
        if (files == null || files.length == 0) { System.err.println("no .in files in " + dir); System.exit(2); }
        Arrays.sort(files, (p, q) -> {
            String a = p.getName().replace(".in", ""), b = q.getName().replace(".in", "");
            try { return Integer.compare(Integer.parseInt(a), Integer.parseInt(b)); }
            catch (NumberFormatException e) { return a.compareTo(b); }
        });

        String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
        String cp = System.getProperty("java.class.path");
        System.out.println("algo = " + algo + ", wall time = median of " + repeat + " runs (includes JVM startup)");
        System.out.println();
        System.out.println("| Test | Size | Parent | Cells | Regions | Ratio (regions/cells) | Valid | Wall ms | Core ms |");
        System.out.println("|---|---|---|---:|---:|---:|---|---:|---:|");
        long totCells = 0, totRegions = 0; double totWall = 0; int passed = 0;
        for (File f : files) {
            File outFile = File.createTempFile("grader", ".out");
            outFile.deleteOnExit();
            ArrayList<Double> times = new ArrayList<>();
            int exit = 0;
            for (int r = 0; r < repeat; r++) {
                ProcessBuilder pb = new ProcessBuilder(java, "-cp", cp, "Main", "--algo=" + algo);
                pb.redirectInput(f);
                pb.redirectOutput(outFile);
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                long t0 = System.nanoTime();
                Process p = pb.start();
                exit = p.waitFor();
                times.add((System.nanoTime() - t0) / 1e6);
            }
            Collections.sort(times);
            double wall = times.get(times.size() / 2);

            SpatialMap m;
            try (FileInputStream in = new FileInputStream(f)) { m = SpatialMap.parse(SpatialMap.readAll(in)); }
            Validator.Result res = Validator.validate(m, Files.readAllBytes(outFile.toPath()));
            boolean ok = res.ok && exit == 0;

            // in-process core time (best of 3, JIT warm after first)
            double core = Double.MAX_VALUE;
            byte[] input = Files.readAllBytes(f.toPath());
            for (int r = 0; r < 3; r++) {
                long t0 = System.nanoTime();
                SpatialMap mm = SpatialMap.parse(input);
                IntList rects = Main.run(mm, algo);
                Main.write(mm, rects, NULL);
                core = Math.min(core, (System.nanoTime() - t0) / 1e6);
            }

            String name = f.getName();
            System.out.printf("| %s | %dx%d | %dx%d | %d | %d | %.6f | %s | %.0f | %.1f |%n",
                    name, m.W, m.H, m.px, m.py, res.cells, res.regions, res.ratio(),
                    ok ? "yes" : "NO", wall, core);
            if (!ok) for (String e : res.errors) System.out.println("    " + e);
            if (!name.equals("0.in")) {               // 0.in is an ungraded worked example
                totCells += res.cells; totRegions += res.regions; totWall += wall;
                if (ok) passed++;
            }
        }
        System.out.println();
        System.out.printf("Graded tests (1..8): passed %d, total regions %d, total cells %d, overall ratio %.6f, total wall %.0f ms%n",
                passed, totRegions, totCells, totCells == 0 ? 0 : (double) totRegions / totCells, totWall);
    }

    static final OutputStream NULL = new OutputStream() {
        @Override public void write(int b) { }
        @Override public void write(byte[] b, int off, int len) { }
    };
}
