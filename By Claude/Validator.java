import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * Independent checker for compressor output.
 *
 *   java Validator <map.in> <regions.out>
 *
 * Checks every record is "x,y,width,height,label" with integer fields, positive
 * sizes, lies inside the model and inside exactly one parent block, uses a known
 * label, covers only cells with that label, and that every cell is covered
 * exactly once (no gaps, no overlaps). Prints region count and compression ratio.
 * Exit code 0 = valid, 1 = invalid.
 */
public class Validator {

    static final class Result {
        boolean ok = true;
        long regions, cells;
        ArrayList<String> errors = new ArrayList<>();
        void fail(String msg) { ok = false; if (errors.size() < 20) errors.add(msg); }
        double ratio() { return cells == 0 ? 0 : (double) regions / cells; }
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            System.err.println("usage: java Validator <map.in> <regions.out>");
            System.exit(2);
        }
        SpatialMap m;
        try (FileInputStream in = new FileInputStream(args[0])) { m = SpatialMap.parse(SpatialMap.readAll(in)); }
        byte[] out;
        try (FileInputStream in = new FileInputStream(args[1])) { out = SpatialMap.readAll(in); }
        Result r = validate(m, out);
        System.out.println((r.ok ? "VALID" : "INVALID") + "  regions=" + r.regions + "  cells=" + r.cells
                + String.format("  ratio=%.6f", r.ratio()));
        for (String e : r.errors) System.out.println("  " + e);
        System.exit(r.ok ? 0 : 1);
    }

    static Result validate(SpatialMap m, byte[] out) {
        Result res = new Result();
        final int W = m.W, H = m.H;
        res.cells = (long) W * H;
        HashMap<String, Integer> nameToLabel = new HashMap<>();
        for (int i = 0; i < m.labelCount; i++) nameToLabel.put(m.names[i], i);
        byte[] cover = new byte[W * H];

        String text = new String(out, StandardCharsets.UTF_8);
        int lineNo = 0, pos = 0, n = text.length();
        while (pos < n) {
            int e = text.indexOf('\n', pos);
            if (e < 0) e = n;
            String line = text.substring(pos, e).trim();
            pos = e + 1;
            lineNo++;
            if (line.isEmpty()) continue;
            res.regions++;
            String[] f = line.split(",", 5);
            if (f.length != 5) { res.fail("line " + lineNo + ": expected 5 fields: " + line); continue; }
            int x, y, w, h;
            try {
                x = Integer.parseInt(f[0].trim()); y = Integer.parseInt(f[1].trim());
                w = Integer.parseInt(f[2].trim()); h = Integer.parseInt(f[3].trim());
            } catch (NumberFormatException ex) { res.fail("line " + lineNo + ": non-integer field: " + line); continue; }
            Integer label = nameToLabel.get(f[4].trim());
            if (label == null) { res.fail("line " + lineNo + ": unknown label '" + f[4].trim() + "'"); continue; }
            if (w <= 0 || h <= 0) { res.fail("line " + lineNo + ": non-positive size"); continue; }
            if (x < 0 || y < 0 || (long) x + w > W || (long) y + h > H) {
                res.fail("line " + lineNo + ": outside the model: " + line); continue;
            }
            if (x / m.px != (x + w - 1) / m.px || y / m.py != (y + h - 1) / m.py) {
                res.fail("line " + lineNo + ": crosses a parent-region boundary: " + line); continue;
            }
            for (int j = y; j < y + h; j++) {
                int b = j * W;
                for (int i = x; i < x + w; i++) {
                    if (m.cell[b + i] != label) {
                        res.fail("line " + lineNo + ": cell (" + i + "," + j + ") has label "
                                + m.names[m.cell[b + i]] + ", region says " + m.names[label]);
                    }
                    if (cover[b + i] != 0) res.fail("line " + lineNo + ": overlap at cell (" + i + "," + j + ")");
                    else cover[b + i] = 1;
                }
            }
        }
        long gaps = 0;
        for (int k = 0; k < cover.length; k++) {
            if (cover[k] == 0) {
                if (gaps == 0) res.fail("gap: cell (" + (k % W) + "," + (k / W) + ") is not covered");
                gaps++;
            }
        }
        if (gaps > 1) res.fail("total uncovered cells: " + gaps);
        return res;
    }
}
