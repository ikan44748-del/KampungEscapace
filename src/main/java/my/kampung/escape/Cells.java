package my.kampung.escape;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;

import java.util.ArrayList;
import java.util.List;

/** Format kedudukan "x,y,z[,yaw]" dan operasi kawasan. */
final class Cells {
    static String format(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    static String format(Location l) {
        return l.getX() + "," + l.getY() + "," + l.getZ() + "," + l.getYaw();
    }

    static Location parse(World w, String s) {
        String[] p = s.split(",");
        return new Location(w, Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]),
                p.length > 3 ? Float.parseFloat(p[3]) : 0f, 0f);
    }

    /** Semua blok dalam "x1,y1,z1,x2,y2,z2". */
    static List<Block> region(World w, String s) {
        int[] v = java.util.Arrays.stream(s.split(",")).mapToInt(Integer::parseInt).toArray();
        List<Block> out = new ArrayList<>();
        for (int x = v[0]; x <= v[3]; x++)
            for (int y = v[1]; y <= v[4]; y++)
                for (int z = v[2]; z <= v[5]; z++) out.add(w.getBlockAt(x, y, z));
        return out;
    }

    static void fill(World w, String region, Material m) {
        List<Block> blocks = region(w, region);
        blocks.forEach(b -> b.setType(m, false));
        blocks.forEach(Cells::connect);
    }

    /** Sambungkan pagar, panel kaca dan jeriji (diletak tanpa physics). */
    static void connect(Block b) {
        BlockData data = b.getBlockData();
        if (!(data instanceof MultipleFacing mf)) return;
        boolean fence = Tag.FENCES.isTagged(b.getType());
        boolean pane = b.getType().name().endsWith("_PANE") || b.getType() == Material.IRON_BARS;
        if (!fence && !pane) return;
        for (BlockFace f : mf.getAllowedFaces()) {
            Material n = b.getRelative(f).getType();
            boolean same = fence ? Tag.FENCES.isTagged(n) : n.name().endsWith("_PANE") || n == Material.IRON_BARS;
            mf.setFace(f, same || n.isOccluding());
        }
        b.setBlockData(mf, false);
    }
}
