package io.github.chaosz.harmonysystemui.core;

import io.github.chaosz.harmonysystemui.core.Controls.Cell;
import io.github.chaosz.harmonysystemui.core.Controls.Key;
import io.github.chaosz.harmonysystemui.core.Controls.Order;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Move whole native controls without changing their size, parent, data model or expansion zone.
 * On a regular host grid the large cards can exchange different shapes (e.g. media vs two rows
 * of switches). Cover exactly the cells they already occupied. Never consume an empty cell.
 */
public final class CardPlacement {
    private CardPlacement() {}

    public record Grid(int width, int height, int columns, int cellWidth, int cellHeight,
                       int gapX, int gapY, boolean rtl) {
        boolean regular() {
            return width > 0 && height > 0 && columns >= 2 && columns <= 12 && cellWidth > 0
                    && cellHeight > 0 && gapX >= 0 && gapY >= 0 && cellWidth <= width && cellHeight <= height
                    && gapX <= width && gapY <= height && (long)cellWidth * columns + (long)gapX * (columns-1) <= width;
        }

        int x(int col, int w) {
            int start = col * (cellWidth + gapX);
            return rtl ? width - start - w : start;
        }
    }

    public record Slot(Cell cell, int left, int top, int columns, int rows) {
        boolean covered(Grid g) {
            return left >= 0 && top >= 0 && cell.width() > 0 && cell.height() > 0
                    && left <= g.width-cell.width() && top <= g.height-cell.height();
        }
        boolean regular(Grid g) {
            return covered(g) && columns >= 1 && columns <= 4 && rows >= 1 && rows <= 2
                    && cell.column() >= 0 && cell.column() <= g.columns - columns
                    && cell.row() >= 0 && cell.row() <= 256 && left == g.x(cell.column(), cell.width())
                    && cell.width() == columns*(long)g.cellWidth + (columns-1L)*g.gapX
                    && cell.height() == rows*(long)g.cellHeight + (rows-1L)*g.gapY;
        }
        int baseline(Grid g) { return top - cell.row() * (g.cellHeight + g.gapY); }
    }
    public record Position(int left, int top) {}
    private record Choice(long bits, Position destination) {}

    public static Position[] plan(Grid g, List<Slot> actual, Order order) {
        int n = actual.size();
        var original = new Position[n];
        for (int i=0; i<n; i++) original[i] = new Position(actual.get(i).left, actual.get(i).top);
        if (order.nativeOrder() || n < 2 || n > 256) return original;
        ArrayList<Cell> cells = new ArrayList<>(n);
        var seen = EnumSet.noneOf(Key.class);
        var duplicate = EnumSet.noneOf(Key.class);
        for (Slot s : actual) {
            Cell c = s.cell;
            if (c.key() != null && !seen.add(c.key())) duplicate.add(c.key());
            if (c.zone() >= 0 && !s.covered(g)) return original;
            cells.add(c);
        }

        // First form a complete, safe equal-size permutation even on irregular layouts.
        int[] equal = Controls.arrange(cells, order);
        var target = new Position[n];
        for (int i=0; i<n; ++i) target[i] = original[equal[i]];
        if (g.regular()) {
            Map<Integer, ArrayList<Integer>> zones = new HashMap<>();
            for (int i=0; i<n; i++) {
                Cell c = cells.get(i);
                if (c.zone()<0 || c.key()==null || c.key().small() || duplicate.contains(c.key())) continue;
                zones.computeIfAbsent(c.zone(), k -> new ArrayList<>()).add(i);
            }
            for (var indices : zones.values()) {
                if (indices.size()<2) continue;
                indices.sort(Comparator.comparingInt(i -> order.cards().indexOf(cells.get(i).key())));
                pack(g, actual, indices, target);
            }
        }
        // Unknown shapes, stale measurements and overlaps must never result in a partial permutation.
        for (int i=0; i<n; ++i) {
            if (target[i].equals(original[i])) continue;
            for (int j=0; j<n; ++j) if (i!=j && overlaps(cells.get(i), target[i], cells.get(j), target[j]))
                return original;
        }
        return target;
    }

    private static boolean overlaps(Cell a, Position x, Cell b, Position y) {
        return a.width()>0 && a.height()>0 && b.width()>0 && b.height()>0
                && (long)x.left < (long)y.left + b.width() && (long)y.left < (long)x.left + a.width()
                && (long)x.top < (long)y.top + b.height() && (long)y.top < (long)x.top + a.height();
    }

    private static void pack(Grid g, List<Slot> list, List<Integer> indices, Position[] target) {
        int base = list.get(indices.get(0)).baseline(g);
        // Row-major order, including on RTL devices. A group has at most six distinct card types.
        TreeMap<Integer, Long> cells = new TreeMap<>();
        for (int index : indices) {
            Slot s = list.get(index);
            if (!s.regular(g) || s.baseline(g) != base) return;
            for (int r=0; r<s.rows; r++) for (int c=0; c<s.columns; c++) {
                int pos = (r+s.cell.row())*g.columns+c+s.cell.column();
                if (cells.size() >= 63 || cells.put(pos, 1L << cells.size()) != null) return;
            }
        }
        List<List<Choice>> all = new ArrayList<>();
        for (int index : indices) {
            Slot s = list.get(index);
            ArrayList<Choice> options = new ArrayList<>();
            for (int key : cells.keySet()) {
                int row=key/g.columns, col=key%g.columns;
                if (col+s.columns>g.columns) continue;
                long bits=0;
                for (int r=0; r<s.rows; r++) for (int c=0; c<s.columns; c++)
                    bits |= cells.getOrDefault(key+r*g.columns+c, 0L);
                if (Long.bitCount(bits)!=s.rows*s.columns) continue;
                int x=g.x(col,s.cell.width()), y=base+row*(g.cellHeight+g.gapY);
                options.add(new Choice(bits, new Position(x,y)));
            }
            all.add(options);
        }
        var result = new Position[indices.size()];
        if (solve(all, result, 0, 0L, new int[]{2048}))
            for (int i=0; i<result.length; i++) target[indices.get(i)] = result[i];
    }

    // First fit with bounded backtracking for a later wide tile. Runs on geometry changes only.
    private static boolean solve(List<List<Choice>> all, Position[] result, int depth, long used, int[] budget) {
        if (depth==result.length) return true;
        for (Choice c : all.get(depth)) {
            if (--budget[0]<0) return false;
            if ((used & c.bits)!=0) continue;
            result[depth]=c.destination;
            if (solve(all, result, depth+1, used|c.bits, budget)) return true;
        }
        return false;
    }
}
