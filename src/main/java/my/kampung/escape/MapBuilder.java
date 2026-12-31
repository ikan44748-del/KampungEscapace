package my.kampung.escape;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * Penjana Rumah Tradisional Tok Aki. Koordinat tempatan: x 0..63, y 0..15 (0 = tanah), z 0..27.
 * Lantai rumah y=3. Dinding pemisah z=13. Pemain A: z 5..12, Pemain B: z 14..21.
 */
final class MapBuilder {
    static final String TAG = "ke_map";
    private static final int PER_TICK = 1500, DIV = 13;

    private record Op(int x, int y, int z, String data) {}

    private final KampungEscape plugin;
    private final Deque<Op> ops = new ArrayDeque<>();
    private final Map<Long, String> plan = new LinkedHashMap<>(); // kedudukan -> blok akhir
    private boolean busy;
    private World world;
    private int ox, oy, oz;

    MapBuilder(KampungEscape plugin) {
        this.plugin = plugin;
    }

    boolean busy() {
        return busy;
    }

    private File undoFile() {
        return new File(plugin.getDataFolder(), "undo.yml");
    }

    void build(Player p) {
        if (busy || plugin.game.active) { Text.send(p, "&cTunggu binaan/permainan selesai."); return; }
        if (undoFile().exists()) { Text.send(p, "&cPeta lama masih ada. Guna /escape undomap dahulu."); return; }
        world = p.getWorld();
        ox = p.getLocation().getBlockX() + 3;
        oy = p.getLocation().getBlockY() - 1;
        oz = p.getLocation().getBlockZ() - 13;
        if (oy - 1 < world.getMinHeight() || oy + 16 >= world.getMaxHeight()) { Text.send(p, "&cKetinggian tidak sesuai."); return; }
        if (!saveUndo()) { Text.send(p, "&cGagal simpan data undo. Binaan dibatalkan."); return; }
        plan.clear();
        design();
        plan.forEach((k, v) -> ops.add(new Op((int) (k >> 16), (int) (k >> 8 & 255) - 8, (int) (k & 255), v)));
        Text.send(p, "&eMembina " + ops.size() + " blok...");
        run(() -> {
            plan.keySet().forEach(k -> Cells.connect(at((int) (k >> 16), (int) (k >> 8 & 255) - 8, (int) (k & 255))));
            entities();
            saveArena();
            Text.send(p, "&aRumah Tok Aki siap! Set lobi dengan /escape setlobby jika mahu.");
        });
    }

    private void run(Runnable done) {
        busy = true;
        Bukkit.getScheduler().runTaskTimer(plugin, task -> {
            for (int i = 0; i < PER_TICK && !ops.isEmpty(); i++) {
                Op o = ops.poll();
                at(o.x(), o.y(), o.z()).setBlockData(Bukkit.createBlockData(o.data()), false);
            }
            if (ops.isEmpty()) {
                task.cancel();
                busy = false;
                done.run();
            }
        }, 1L, 1L);
    }

    private boolean saveUndo() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> blocks = new ArrayList<>(33000);
        for (int dy = -1; dy <= 15; dy++)
            for (int x = 0; x < 64; x++)
                for (int z = 0; z < 28; z++)
                    blocks.add(x + ";" + dy + ";" + z + ";" + at(x, dy, z).getBlockData().getAsString());
        y.set("world", world.getName());
        y.set("origin", Cells.format(ox, oy, oz));
        y.set("blocks", blocks);
        try {
            y.save(undoFile());
            return true;
        } catch (IOException e) {
            plugin.getLogger().severe(e.getMessage());
            return false;
        }
    }

    /** Pulihkan blok asal. Isi bekas (chest dll.) asal tidak disimpan. */
    void undo(Player p) {
        if (busy || plugin.game.active) { Text.send(p, "&cTunggu binaan/permainan selesai."); return; }
        if (!undoFile().exists()) { Text.send(p, "&cTiada data undo."); return; }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(undoFile());
        world = Bukkit.getWorld(y.getString("world", ""));
        if (world == null) { Text.send(p, "&cDunia tidak dimuatkan."); return; }
        String[] o = y.getString("origin").split(",");
        ox = Integer.parseInt(o[0]);
        oy = Integer.parseInt(o[1]);
        oz = Integer.parseInt(o[2]);
        removeEntities();
        for (String s : y.getStringList("blocks")) {
            String[] a = s.split(";", 4);
            ops.add(new Op(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]), a[3]));
        }
        run(() -> {
            removeEntities();
            if (!undoFile().delete()) plugin.getLogger().warning("undo.yml tidak dapat dipadam");
            plugin.getConfig().set("arena", null);
            plugin.saveConfig();
            Text.send(p, "&aKawasan dipulihkan.");
        });
    }

    private void removeEntities() {
        for (int cx = ox >> 4; cx <= (ox + 63) >> 4; cx++)
            for (int cz = oz >> 4; cz <= (oz + 27) >> 4; cz++)
                for (Entity e : world.getChunkAt(cx, cz).getEntities())
                    if (e.getScoreboardTags().contains(TAG) || e.getScoreboardTags().contains(Rooms.PUZZLE_TAG)) e.remove();
    }

    // ---------------- alat reka bentuk ----------------

    private Block at(int x, int y, int z) {
        return world.getBlockAt(ox + x, oy + y, oz + z);
    }

    private static long key(int x, int y, int z) {
        return (long) x << 16 | (long) (y + 8) << 8 | z;
    }

    private void set(int x, int y, int z, String data) {
        plan.put(key(x, y, z), data);
    }

    private void box(int x1, int y1, int z1, int x2, int y2, int z2, String data) {
        for (int x = x1; x <= x2; x++)
            for (int y = y1; y <= y2; y++)
                for (int z = z1; z <= z2; z++) set(x, y, z, data);
    }

    /** Letak perabot hanya jika ruang kosong dan ada lantai. */
    private boolean free(int x, int y, int z) {
        return "air".equals(plan.get(key(x, y, z)));
    }

    private void deco(int x, int z, String data) {
        if (free(x, 4, z) && !free(x, 3, z)) set(x, 4, z, data);
    }

    // ---------------- reka bentuk ----------------

    private void design() {
        box(0, 1, 0, 63, 15, 27, "air");
        box(0, -1, 0, 63, -1, 27, "dirt");
        box(0, 0, 0, 63, 0, 27, "grass_block");
        garden();
        house();
        courtyard();
        room1();
        room2();
        room3();
        room4();
        furnish();
    }

    private void garden() {
        // sungai kecil, teratai dan tebu
        box(1, 0, 1, 62, 0, 2, "water");
        box(0, 0, 0, 63, 0, 0, "sand");
        box(0, 0, 3, 63, 0, 3, "coarse_dirt");
        for (int x = 3; x < 62; x += 7) set(x, 1, 2, "lily_pad");
        for (int x = 1; x < 62; x += 5) {
            set(x, 1, 0, "sugar_cane");
            set(x, 2, 0, "sugar_cane");
        }
        for (int x = 2; x < 62; x += 9) { // buluh
            for (int y = 1; y <= 5; y++) set(x, y, 26, "bamboo[leaves=" + (y > 3 ? "large" : "none") + "]");
            for (int y = 1; y <= 3; y++) set(x + 1, y, 27, "bamboo");
        }
        for (int[] t : new int[][]{{1, 6}, {1, 21}, {60, 24}, {62, 6}, {27, 25}, {44, 25}}) tree(t[0], t[1], t[0] % 2 == 0 ? "azalea_leaves" : "oak_leaves");
        for (int x = 6; x < 60; x += 12) { // tiang tanglung
            for (int y = 1; y <= 3; y++) set(x, y, 24, "spruce_fence");
            set(x, 4, 24, "lantern");
        }
        for (int[] c : new int[][]{{1, 10}, {62, 13}}) set(c[0], 1, c[1], "campfire");
        for (int[] h : new int[][]{{1, 17}, {2, 18}, {62, 19}, {62, 20}}) set(h[0], 1, h[1], "hay_block");
        set(1, 2, 17, "hay_block");
    }

    private void tree(int x, int z, String leaves) {
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++)
                for (int y = 4; y <= 6; y++)
                    if (Math.abs(dx) + Math.abs(dz) + (y - 4) <= 3 && x + dx >= 0 && x + dx < 64 && z + dz >= 0 && z + dz < 28)
                        set(x + dx, y, z + dz, leaves + "[persistent=true]");
        for (int y = 1; y <= 4; y++) set(x, y, z, "oak_log");
    }

    private void house() {
        // tiang panggung dan lantai
        for (int x = 4; x <= 46; x += 6)
            for (int z = 4; z <= 22; z += 6) box(x, 1, z, x, 2, z, "stripped_dark_oak_log");
        box(4, 3, 4, 46, 3, 22, "spruce_planks");
        for (int z : new int[]{4, 22}) {
            box(4, 4, z, 46, 8, z, "stripped_spruce_wood");
            for (int x = 4; x <= 46; x += 6) box(x, 4, z, x, 8, z, "stripped_dark_oak_log");
            for (int x = 7; x < 46; x += 6) box(x, 6, z, x + 1, 6, z, "glass_pane");
        }
        box(4, 4, 5, 4, 8, 21, "stripped_spruce_wood");
        // bumbung berlapis
        for (int x = 3; x <= 47; x++) {
            for (int z = 3; z <= 23; z++) {
                int h = Math.min(z - 3, 23 - z), y = 9 + h / 2;
                String facing = z < DIV ? "south" : "north";
                String data = h % 2 == 0 ? "dark_oak_stairs[facing=" + facing + "]"
                        : x % 8 == 4 ? "light_gray_stained_glass" : h % 4 == 1 ? "mangrove_planks" : "dark_oak_planks";
                if (z == DIV) data = "dark_oak_planks";
                set(x, y, z, data);
                if (z == DIV) set(x, y + 1, z, "spruce_slab");
            }
        }
        // tebar layar berukir
        for (int x : new int[]{4, 46})
            for (int z = 4; z <= 22; z++) {
                int top = 9 + Math.min(z - 3, 23 - z) / 2;
                for (int y = 9; y < top; y++) set(x, y, z, (y + z) % 3 == 0 ? "stripped_mangrove_log" : "mangrove_planks");
            }
        for (int x : new int[]{3, 47}) set(x, 15, DIV, "lightning_rod");
        // dinding pemisah & dinding bilik (penuh sampai bumbung)
        for (int x = 5; x <= 45; x++) divider(x, DIV, true);
        for (int x : new int[]{15, 28, 38, 46})
            for (int z = 5; z <= 21; z++) {
                int top = 8 + Math.min(z - 3, 23 - z) / 2;
                box(x, 4, z, x, top, z, z == DIV ? "stripped_dark_oak_log" : "spruce_planks");
            }
        // pintu pagar setiap bilik
        for (int[] g : new int[][]{{15, 0}, {28, 1}, {38, 2}, {46, 3}}) {
            String mat = g[1] == 3 ? "iron_bars" : "spruce_fence";
            box(g[0], 4, 8, g[0], 6, 9, mat);
            box(g[0], 4, 17, g[0], 6, 18, mat);
        }
    }

    private void divider(int x, int z, boolean tall) {
        set(x, 4, z, "spruce_fence");
        box(x, 5, z, x, 8, z, x % 5 == 0 ? "spruce_fence" : "glass_pane");
        if (tall) {
            set(x, 9, z, "spruce_trapdoor[facing=north,open=true]");
            box(x, 10, z, x, 13, z, "glass_pane");
        }
    }

    private void courtyard() {
        box(47, 3, 4, 61, 3, 22, "stripped_oak_wood");
        for (int x = 47; x <= 61; x += 7)
            for (int z = 4; z <= 22; z += 6) box(x, 1, z, x, 2, z, "stripped_spruce_log");
        for (int y = 4; y <= 7; y++) {
            box(47, y, 4, 61, y, 4, "spruce_fence");
            box(47, y, 22, 61, y, 22, "spruce_fence");
            box(61, y, 5, 61, y, 21, "spruce_fence");
        }
        box(47, 4, DIV, 60, 7, DIV, "glass_pane");
        for (int side : new int[]{-1, 1}) { // -1 = A, 1 = B
            int z = DIV + side * 6;
            set(50, 4, z, "spruce_planks");
            set(52, 5, z - side, "spruce_planks");
            set(54, 5, z, "spruce_planks");
            set(54, 6, z, "light_weighted_pressure_plate");
            box(51, 1, DIV + side * 3 - 1, 53, 1, DIV + side * 3 + 1, "iron_block");
            set(52, 2, DIV + side * 3, "beacon");
            set(52, 3, DIV + side * 3, "red_stained_glass");
            set(53, 4, DIV + side * 3, "stone_button[face=floor]");
            set(50, 4, DIV + side * 2, "red_concrete");
        }
        // Padang Kemenangan
        for (int x = 57; x <= 60; x++)
            for (int z = 11; z <= 15; z++) set(x, 3, z, (x + z) % 2 == 0 ? "lime_terracotta" : "yellow_terracotta");
        for (int[] c : new int[][]{{48, 5}, {48, 21}, {60, 5}, {60, 21}}) {
            box(c[0], 4, c[1], c[0], 5, c[1], "spruce_fence");
            set(c[0], 6, c[1], "lantern");
        }
    }

    private void room1() {
        // Pemain A: mural di belakang kaca
        for (int x = 8; x <= 11; x++) {
            box(x, 5, 4, x, 6, 4, "white_terracotta");
            box(x, 5, 5, x, 6, 5, "glass_pane");
        }
        // butang berwarna (MERAH, KUNING, HIJAU, BIRU) untuk A dan B
        int[] za = {6, 7, 10, 11}, zb = {15, 16, 19, 20};
        String[] col = {"red", "yellow", "lime", "blue"};
        for (int i = 0; i < 4; i++)
            for (int z : new int[]{za[i], zb[i]}) {
                set(15, 5, z, col[i] + "_concrete");
                set(14, 5, z, "stone_button[face=wall,facing=west]");
            }
        set(14, 5, 21, "lever[face=wall,facing=west]");
        set(9, 4, 20, "lectern[facing=north]");
        for (int i = 0; i < 4; i++) set(7 + i * 2, 6, 21, "oak_wall_sign[facing=north]");
        for (int i = 0; i < 4; i++) set(7 + i * 2, 6, 22, "stripped_spruce_wood");
    }

    private void room2() {
        for (int z : new int[]{6, 8, 10, 12}) set(22, 4, z, "heavy_weighted_pressure_plate");
        // jurang lava di sisi B
        box(19, 1, 13, 25, 2, 22, "stone_bricks");
        box(20, 1, 14, 24, 1, 21, "lava");
        box(20, 2, 14, 24, 3, 21, "air");
        box(16, 6, 22, 19, 6, 22, "stripped_spruce_wood");
        set(27, 5, 15, "lever[face=wall,facing=west]");
        set(19, 4, 21, "water_cauldron[level=3]");
    }

    private void room3() {
        box(30, 3, 14, 36, 3, 20, "dark_oak_planks");
        box(30, 4, 21, 36, 5, 21, "bookshelf");
        // balkoni kaca Pemain A + tangga
        box(29, 6, 8, 37, 6, 12, "glass");
        for (int i = 0; i < 3; i++) {
            set(30 + i, 4 + i, 7, "spruce_stairs[facing=east]");
            for (int y = 4; y < 4 + i; y++) set(30 + i, y, 7, "spruce_planks");
        }
        set(37, 5, 15, "lever[face=wall,facing=west]");
    }

    private void room4() {
        set(42, 4, 8, "ender_chest[facing=west]");
        set(42, 4, 18, "ender_chest[facing=west]");
        for (int z : new int[]{8, 18}) set(43, 4, z, "anvil");
    }

    private void furnish() {
        String[] carpets = {"red_carpet", "yellow_carpet", "green_carpet"};
        int[][] carpetRooms = {{6, 12}, {17, 18}, {26, 27}, {40, 41}};
        for (int[] r : carpetRooms)
            for (int x = r[0]; x <= r[1]; x++)
                for (int z : new int[]{8, 9, 10, 16, 17, 18}) deco(x, z, carpets[(x + z) % 3]);
        String[] items = {"bookshelf", "potted_fern", "barrel[facing=up]", "potted_blue_orchid", "smoker[facing=south]",
                "crafting_table", "furnace[facing=south]", "potted_azalea_bush", "loom"};
        int[][] rooms = {{5, 14}, {16, 27}, {29, 37}, {39, 45}};
        for (int[] r : rooms) {
            int n = 0;
            for (int x = r[0]; x <= r[1] - 1; x++, n++) {
                deco(x, 5, items[n % items.length]);
                deco(x, 21, items[(n + 3) % items.length].replace("facing=south", "facing=north"));
            }
            int mid = (r[0] + r[1]) / 2;
            for (int z : new int[]{8, 18}) { // rasuk & tanglung gantung
                if (r[0] == 29 && z == 8) continue;
                box(mid, 8, z - 3, mid, 8, z + 3, "stripped_spruce_log[axis=z]");
                set(mid, 7, z, "lantern[hanging=true]");
            }
            // cerobong bata di atas dapur
            set(r[0] + 1, 4, 5, "smoker[facing=south]");
            box(r[0] + 1, 5, 5, r[0] + 1, 14, 5, "bricks");
        }
        for (int x = 31; x <= 35; x += 4) set(x, 4, 12, "lantern");
    }

    // ---------------- entiti & konfigurasi ----------------

    private void entities() {
        Material[] tools = {Material.IRON_HOE, Material.BOWL, Material.FISHING_ROD, Material.BREAD};
        int[] stands = {6, 17, 26, 44};
        for (int i = 0; i < stands.length; i++) {
            for (int z : new int[]{11, 15}) {
                if (!at(stands[i], 4, z).getType().isAir() && !Tag.WOOL_CARPETS.isTagged(at(stands[i], 4, z).getType())) continue;
                Location l = at(stands[i], 4, z).getLocation().add(0.5, 0.1, 0.5);
                l.setYaw(z < DIV ? 180 : 0);
                ItemStack held = new ItemStack(tools[i]);
                world.spawn(l, ArmorStand.class, s -> {
                    s.addScoreboardTag(TAG);
                    s.setArms(true);
                    s.setInvulnerable(true);
                    s.setGravity(false);
                    EntityEquipment eq = s.getEquipment();
                    eq.setHelmet(new ItemStack(Material.LEATHER_HELMET));
                    eq.setChestplate(new ItemStack(Material.LEATHER_CHESTPLATE));
                    eq.setLeggings(new ItemStack(Material.LEATHER_LEGGINGS));
                    eq.setItemInMainHand(held);
                });
            }
        }
        for (int x : new int[]{12, 26, 34, 41}) {
            painting(x, 6, 5, BlockFace.SOUTH);
            painting(x, 6, 21, BlockFace.NORTH);
        }
    }

    private void painting(int x, int y, int z, BlockFace face) {
        if (!at(x, y, z).getType().isAir() || !at(x, y, z).getRelative(face.getOppositeFace()).getType().isSolid()) return;
        try {
            world.spawn(at(x, y, z).getLocation(), Painting.class, p -> {
                p.setFacingDirection(face, true);
                p.addScoreboardTag(TAG);
            });
        } catch (IllegalArgumentException ignored) {
            // tiada ruang untuk lukisan
        }
    }

    private String pos(int x, int y, int z) {
        return Cells.format(ox + x, oy + y, oz + z);
    }

    private String region(int x1, int y1, int z1, int x2, int y2, int z2) {
        return pos(x1, y1, z1) + "," + pos(x2, y2, z2);
    }

    private String spot(double x, double y, double z) {
        return (ox + x) + "," + (oy + y) + "," + (oz + z) + ",-90";
    }

    private void saveArena() {
        var c = plugin.getConfig();
        c.set("arena", null);
        c.set("arena.world", world.getName());
        c.set("arena.origin", pos(0, 0, 0));
        c.set("arena.lobby", spot(2.5, 1, 13.5));
        double[][] sp = {{6.5, 9.5, 6.5, 17.5}, {17.5, 9.5, 17.5, 17.5}, {29.5, 6.5, 29.5, 17.5},
                {39.5, 8.5, 39.5, 18.5}, {48.5, 8.5, 48.5, 18.5}};
        for (int i = 0; i < 5; i++) {
            c.set("arena.spawns." + (i + 1) + ".A", spot(sp[i][0], 4, sp[i][1]));
            c.set("arena.spawns." + (i + 1) + ".B", spot(sp[i][2], 4, sp[i][3]));
        }
        int[] gx = {15, 28, 38, 46};
        for (int i = 0; i < 4; i++) {
            c.set("arena.gates." + (i + 1), List.of(region(gx[i], 4, 8, gx[i], 6, 9), region(gx[i], 4, 17, gx[i], 6, 18)));
            c.set("arena.gate-material." + (i + 1), i == 3 ? "IRON_BARS" : "SPRUCE_FENCE");
        }
        c.set("arena.divider", region(47, 4, DIV, 60, 7, DIV));
        c.set("arena.divider-z", pos(0, 0, DIV));
        c.set("arena.r1.buttons.A", List.of(pos(14, 5, 6), pos(14, 5, 7), pos(14, 5, 10), pos(14, 5, 11)));
        c.set("arena.r1.buttons.B", List.of(pos(14, 5, 15), pos(14, 5, 16), pos(14, 5, 19), pos(14, 5, 20)));
        c.set("arena.r1.lever", pos(14, 5, 21));
        c.set("arena.r1.lectern", pos(9, 4, 20));
        c.set("arena.r1.mural", List.of(pos(8, 5, 4), pos(9, 5, 4), pos(10, 5, 4), pos(11, 5, 4)));
        c.set("arena.r1.signs", List.of(pos(7, 6, 21), pos(9, 6, 21), pos(11, 6, 21), pos(13, 6, 21)));
        c.set("arena.r2.plates", List.of(pos(22, 4, 6), pos(22, 4, 8), pos(22, 4, 10), pos(22, 4, 12)));
        c.set("arena.r2.plate-frames", List.of(pos(23, 4, 6), pos(23, 4, 8), pos(23, 4, 10), pos(23, 4, 12)));
        c.set("arena.r2.clue-frames", List.of(pos(19, 6, 21), pos(18, 6, 21), pos(17, 6, 21), pos(16, 6, 21)));
        c.set("arena.r2.bridge", region(20, 3, 17, 24, 3, 18));
        c.set("arena.r2.lever", pos(27, 5, 15));
        c.set("arena.r3.grid", pos(30, 3, 14));
        c.set("arena.r3.lever", pos(37, 5, 15));
        c.set("arena.r4.chest.A", pos(42, 4, 8));
        c.set("arena.r4.chest.B", pos(42, 4, 18));
        c.set("arena.r5.plate.A", pos(54, 6, 7));
        c.set("arena.r5.plate.B", pos(54, 6, 19));
        c.set("arena.r5.button.A", pos(53, 4, 10));
        c.set("arena.r5.button.B", pos(53, 4, 16));
        c.set("arena.r5.glass.A", pos(52, 3, 10));
        c.set("arena.r5.glass.B", pos(52, 3, 16));
        c.set("arena.r5.target.A", pos(50, 4, 11));
        c.set("arena.r5.target.B", pos(50, 4, 15));
        c.set("arena.r5.padang", region(57, 4, 11, 60, 4, 15));
        plugin.saveConfig();
    }
}
