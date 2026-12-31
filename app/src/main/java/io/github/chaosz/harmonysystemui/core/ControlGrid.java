package io.github.chaosz.harmonysystemui.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import static io.github.chaosz.harmonysystemui.core.Controls.*;

/** A display-only plan. IDs are indices into a single, already authorized host snapshot. */
public final class ControlGrid {
    private ControlGrid() {}

    public enum Section { TOP, TOGGLE, HOST }
    public record Item(int id, Key key, Section section, int columns, int rows) {
        public Item {
            if (id < 0 || columns < 1 || columns > COLUMNS || rows < 1 || rows > 2
                    || section == null || section == Section.TOP && !CARDS.contains(key)
                    || section == Section.TOGGLE && (!LIBRARY.contains(key) || columns != 1 || rows != 1))
                throw new IllegalArgumentException("invalid tile");
        }
    }
    public record Place(Item item, int row, int column) {}
    public record Plan(List<Place> positions, int rows, int toggleStart) {}

    /** Keep platform-only and ambiguous tiles accessible after the edited set, in host order. */
    public static Plan plan(Order order, List<Item> available) {
        if (order.nativeOrder() || available.size() > 256) throw new IllegalArgumentException("host layout");
        ControlGrid grid = new ControlGrid();
        HashSet<Integer> ids = new HashSet<>();
        for (Item item : available) if (!ids.add(item.id)) throw new IllegalArgumentException("duplicate view");
        for (Key key : order.cards()) grid.take(available,key,Section.TOP,0);
        int top = grid.used;
        for (Key key : order.keys()) grid.take(available,key,Section.TOGGLE,top);
        // A device-specific tile can fill a trailing hole, but cannot push an edited toggle down.
        for (Item item : available) if (item.section == Section.HOST) grid.put(item,top);
        grid.out.sort(Comparator.comparingInt(Place::row).thenComparingInt(Place::column));
        return new Plan(List.copyOf(grid.out), grid.used, top);
    }

    private final int[] occupied = new int[512];
    private final List<Place> out = new ArrayList<>();
    private int used;

    private void take(List<Item> items, Key key, Section section, int start) {
        for (Item item : items) if (item.key == key && item.section == section) put(item,start);
    }

    // SceneBoard 0x18e06f, refined to quarter-width cells for the two physical vertical sliders.
    private void put(Item item, int start) {
        for (int y = start; y + item.rows <= occupied.length; y++) {
            for (int x = 0; x + item.columns <= COLUMNS; x++) {
                if (item.section == Section.TOP && item.columns == 2 && x == 1) continue;
                int mask = ((1 << item.columns) - 1) << x;
                int last = y + item.rows - 1;
                if (((occupied[y] | occupied[last]) & mask) != 0) continue;
                occupied[y] |= mask;
                occupied[last] |= mask;
                used = Math.max(used, last + 1);
                out.add(new Place(item,y,x));
                return;
            }
        }
        throw new IllegalArgumentException("grid too large");
    }
}
