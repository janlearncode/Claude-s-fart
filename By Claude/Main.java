import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Spatial Block Compression - compressor entry point.
 *
 *   javac *.java
 *   java Main < ../tests/1.in > 1.out
 *
 * Reads one map from standard input and writes "x,y,width,height,label"
 * records to standard output. The default algorithm is the optimal
 * partition (OptimalPartitioner). For experiments only:
 *   --algo=optimal | chordgreedy | greedy | greedycol | rows
 *   --budget=<ms>   matching time budget (default 2500 ms)
 */
public class Main {

    /** Matching must finish within this many ms of main() starting (limit is 5 s per map). */
    static final long MATCHING_BUDGET_MS = 2500;

    public static void main(String[] args) throws IOException {
        long start = System.nanoTime(), budget = MATCHING_BUDGET_MS;
        String algo = "optimal";
        for (String a : args) {
            if (a.startsWith("--algo=")) algo = a.substring(7);
            else if (a.startsWith("--budget=")) budget = Long.parseLong(a.substring(9));   // experiments only
        }
        OptimalPartitioner.deadline = start + budget * 1_000_000L;

        SpatialMap m = SpatialMap.parse(SpatialMap.readAll(System.in));
        IntList rects = run(m, algo);
        write(m, rects, new FileOutputStream(FileDescriptor.out));
    }

    static IntList run(SpatialMap m, String algo) {
        switch (algo) {
            case "rows":        return BaselinePartitioners.rows(m);
            case "greedy":      return BaselinePartitioners.greedy(m, false);
            case "greedycol":   return BaselinePartitioners.greedy(m, true);
            case "chordgreedy": return OptimalPartitioner.partition(m, false);
            default:            return OptimalPartitioner.partition(m, true);
        }
    }

    /** Writes region records through one reusable byte buffer (much faster than println). */
    static void write(SpatialMap m, IntList r, OutputStream os) throws IOException {
        byte[][] names = new byte[m.labelCount][];
        for (int i = 0; i < m.labelCount; i++) names[i] = m.names[i].getBytes(StandardCharsets.UTF_8);
        byte[] buf = new byte[1 << 16];
        int p = 0;
        int[] a = r.a;
        for (int k = 0; k < r.size; k += 5) {
            byte[] nm = names[a[k + 4]];
            if (p + 64 + nm.length > buf.length) {
                os.write(buf, 0, p);
                p = 0;
                if (64 + nm.length > buf.length) buf = new byte[64 + nm.length];
            }
            p = putInt(buf, p, a[k]);     buf[p++] = ',';
            p = putInt(buf, p, a[k + 1]); buf[p++] = ',';
            p = putInt(buf, p, a[k + 2]); buf[p++] = ',';
            p = putInt(buf, p, a[k + 3]); buf[p++] = ',';
            System.arraycopy(nm, 0, buf, p, nm.length);
            p += nm.length;
            buf[p++] = '\n';
        }
        os.write(buf, 0, p);
        os.flush();
    }

    private static int putInt(byte[] b, int p, int v) {
        if (v == 0) { b[p++] = '0'; return p; }
        int start = p;
        while (v > 0) { b[p++] = (byte) ('0' + v % 10); v /= 10; }
        for (int i = start, j = p - 1; i < j; i++, j--) { byte t = b[i]; b[i] = b[j]; b[j] = t; }
        return p;
    }
}
