package outbreak;

import java.util.ArrayList;
import java.util.List;

/**
 * Answers "how many zombies are next to me?" without checking every zombie in the city.
 * The map is cut into 10 m cells. Anyone within 10 m has to be in your cell or one of the 8 around it.
 */
public class ZombieGrid {
    static final double CELL = 10;

    private final double left, top;
    private final int columns, rows;
    private final List<Point>[] cells;                         // null until a zombie first enters
    private final List<List<Point>> used = new ArrayList<>();  // so clear() skips the empty ones

    @SuppressWarnings("unchecked")
    public ZombieGrid(City city) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (int e = 0; e < city.edgeCount(); e++) {
            for (double x : city.street(e).xs()) { minX = Math.min(minX, x); maxX = Math.max(maxX, x); }
            for (double y : city.street(e).ys()) { minY = Math.min(minY, y); maxY = Math.max(maxY, y); }
        }
        left = minX;
        top = minY;
        columns = (int) ((maxX - minX) / CELL) + 1;
        rows = (int) ((maxY - minY) / CELL) + 1;
        cells = new List[columns * rows];
    }

    public void clear() {
        for (List<Point> cell : used) cell.clear();
        used.clear();
    }

    public void add(Point zombie) {
        int i = row(zombie) * columns + column(zombie);
        if (cells[i] == null) cells[i] = new ArrayList<>();
        if (cells[i].isEmpty()) used.add(cells[i]);
        cells[i].add(zombie);
    }

    /** Zombies within radius metres. The radius can't be bigger than a cell, or we would miss some. */
    public int countNear(Point p, double radius) {
        if (radius > CELL) throw new IllegalArgumentException("radius " + radius + " is bigger than a cell");
        int count = 0;
        for (int r = Math.max(0, row(p) - 1); r <= Math.min(rows - 1, row(p) + 1); r++) {
            for (int c = Math.max(0, column(p) - 1); c <= Math.min(columns - 1, column(p) + 1); c++) {
                List<Point> cell = cells[r * columns + c];
                if (cell == null) continue;
                for (Point z : cell) if (Math.hypot(z.x() - p.x(), z.y() - p.y()) <= radius) count++;
            }
        }
        return count;
    }

    private int column(Point p) { return (int) ((p.x() - left) / CELL); }

    private int row(Point p) { return (int) ((p.y() - top) / CELL); }
}
