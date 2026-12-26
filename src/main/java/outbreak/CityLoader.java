package outbreak;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Done for you: this is only JSON parsing. */
public final class CityLoader {
    private CityLoader() {}

    /** Row format: [a, b, class, nameId, overRiver, density, x, y, dx, dy, dx, dy, ...] */
    public static List<Street> load() throws IOException {
        ObjectMapper json = new ObjectMapper();
        try (InputStream s = CityLoader.class.getResourceAsStream("/static/streets.json");
             InputStream n = CityLoader.class.getResourceAsStream("/names.json")) {
            int[][] rows = json.readValue(s, int[][].class);
            String[] names = json.readValue(n, String[].class);
            List<Street> out = new ArrayList<>(rows.length);
            for (int[] r : rows) {
                int points = (r.length - 6) / 2;
                double[] xs = new double[points], ys = new double[points];
                double x = 0, y = 0;
                for (int i = 0; i < points; i++) {
                    xs[i] = x += r[6 + 2 * i];
                    ys[i] = y += r[7 + 2 * i];
                }
                out.add(new Street(r[0], r[1], names[r[3]], xs, ys, r[4] == 1));
            }
            return out;
        }
    }
}
