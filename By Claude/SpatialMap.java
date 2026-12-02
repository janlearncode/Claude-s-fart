import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;

/**
 * Parsed 2D labelled map.
 *
 * Cell (x, y) is stored at index y * W + x. Following the supplied example
 * (tests/0.in and tests/0.out), the first grid line of the file is y = 0 and
 * x grows to the right along a line.
 *
 * Tags are mapped to label indices BY NAME: if two tags map to the same name
 * (e.g. "A,sea" and "B,sea") they share one label index, because the output
 * only carries the name and such cells may legally share a region.
 */
final class SpatialMap {
    int W, H, Z;          // x_count, y_count, z_count
    int px, py, pz;       // parent dimensions
    byte[] cell;          // label index of every cell, row-major (y * W + x)
    String[] names;       // label index -> output name
    int labelCount;

    static byte[] readAll(InputStream in) throws IOException {
        byte[] buf = new byte[1 << 16];
        int len = 0;
        while (true) {
            if (len == buf.length) {
                byte[] nb = new byte[buf.length * 2];
                System.arraycopy(buf, 0, nb, 0, len);
                buf = nb;
            }
            int r = in.read(buf, len, buf.length - len);
            if (r < 0) break;
            len += r;
        }
        if (len == buf.length) return buf;
        byte[] out = new byte[len];
        System.arraycopy(buf, 0, out, 0, len);
        return out;
    }

    private static String trim(byte[] b, int s, int e) {
        while (s < e && b[s] <= ' ') s++;
        while (e > s && b[e - 1] <= ' ') e--;
        return new String(b, s, e - s, java.nio.charset.StandardCharsets.UTF_8);
    }

    static SpatialMap parse(byte[] b) {
        SpatialMap m = new SpatialMap();
        int n = b.length;
        int pos = 0;

        // ---- header line: x_count,y_count,z_count,parent_x,parent_y,parent_z
        int lineEnd = pos;
        while (lineEnd < n && b[lineEnd] != '\n') lineEnd++;
        String[] parts = trim(b, pos, lineEnd).split(",");
        if (parts.length < 6) throw new IllegalArgumentException("Bad header line");
        int[] h = new int[6];
        for (int i = 0; i < 6; i++) h[i] = Integer.parseInt(parts[i].trim());
        m.W = h[0]; m.H = h[1]; m.Z = h[2];
        m.px = h[3]; m.py = h[4]; m.pz = h[5];
        if (m.W <= 0 || m.H <= 0 || m.px <= 0 || m.py <= 0)
            throw new IllegalArgumentException("Bad dimensions");
        pos = Math.min(n, lineEnd + 1);

        // ---- tag,label lines until a blank line (or a line without a comma)
        int[] tagToLabel = new int[256];
        java.util.Arrays.fill(tagToLabel, -1);
        HashMap<String, Integer> nameToLabel = new HashMap<>();
        ArrayList<String> names = new ArrayList<>();
        while (pos < n) {
            lineEnd = pos;
            while (lineEnd < n && b[lineEnd] != '\n') lineEnd++;
            String line = trim(b, pos, lineEnd);
            if (line.isEmpty()) { pos = Math.min(n, lineEnd + 1); break; }
            int comma = line.indexOf(',');
            if (comma < 0) break;                 // no blank line: grid starts here
            String tag = line.substring(0, comma).trim();
            String name = line.substring(comma + 1).trim();
            Integer id = nameToLabel.get(name);
            if (id == null) { id = names.size(); names.add(name); nameToLabel.put(name, id); }
            if (!tag.isEmpty()) tagToLabel[tag.charAt(0) & 0xFF] = id;
            pos = Math.min(n, lineEnd + 1);
        }

        // ---- grid: W*H cell characters, whitespace / line breaks ignored
        long total = (long) m.W * m.H * Math.max(1, m.Z);
        if (total > Integer.MAX_VALUE) throw new IllegalArgumentException("Map too large");
        byte[] cell = new byte[(int) total];
        int k = 0;
        while (pos < n && k < total) {
            int c = b[pos++] & 0xFF;
            if (c <= ' ') continue;
            int id = tagToLabel[c];
            if (id < 0) {                          // unmapped tag: use the tag itself as name
                String name = String.valueOf((char) c);
                Integer e = nameToLabel.get(name);
                if (e == null) { e = names.size(); names.add(name); nameToLabel.put(name, e); }
                id = e;
                tagToLabel[c] = id;
            }
            cell[k++] = (byte) id;
        }
        if (k < total) throw new IllegalArgumentException("Grid has " + k + " cells, expected " + total);
        if (names.size() > 127) throw new IllegalArgumentException("Too many labels");
        m.cell = cell;
        m.names = names.toArray(new String[0]);
        m.labelCount = names.size();
        return m;
    }
}
