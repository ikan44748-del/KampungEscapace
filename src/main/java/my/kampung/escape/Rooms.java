package my.kampung.escape;

import my.kampung.escape.Game.Role;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;

import java.util.*;

/** Logik kelima-lima bilik. Dicipta baharu untuk setiap permainan. */
final class Rooms {
    static final String PUZZLE_TAG = "ke_puzzle";
    static final String[] HINTS = {
            "Mural anda ialah jawapan rakan. Simbol pada papan tanda diterjemah oleh buku di lektern. A tekan dahulu, B tekan lalu tarik tuas.",
            "Baca bingkai di dinding dapur dari kiri ke kanan. Pijak plat ikut turutan itu, kemudian B seberang jambatan.",
            "Hanya mata dari atas nampak cahaya. A naik tangga ke balkoni dan beri arahan satu petak demi satu petak.",
            "Klik peti serentak. A sebut nombor ikut turutan, B klik petak yang sama.",
            "Panjat laluan dan pijak kedua-dua plat serentak. Tukar warna suar mengikut blok di sebelah rakan, lalu berdiri di Padang."
    };
    private static final String[] COLORS = {"&cMERAH", "&eKUNING", "&aHIJAU", "&9BIRU"};
    private static final Material[] WOOL = {Material.RED_CONCRETE, Material.YELLOW_CONCRETE, Material.LIME_CONCRETE, Material.BLUE_CONCRETE};
    private static final Material[] TERRA = {Material.RED_TERRACOTTA, Material.YELLOW_TERRACOTTA, Material.LIME_TERRACOTTA, Material.BLUE_TERRACOTTA};
    private static final Material[] GLASS = {Material.RED_STAINED_GLASS, Material.YELLOW_STAINED_GLASS, Material.LIME_STAINED_GLASS, Material.BLUE_STAINED_GLASS};
    private static final Material[] SPICES = {Material.WHEAT, Material.COCOA_BEANS, Material.SUGAR, Material.MELON_SLICE};
    private static final String[] SYMBOLS = {"✿ Bunga", "⚔ Keris", "❀ Padi", "☽ Bulan"};

    private final Game game;
    private final World world;
    private final Random random = new Random();

    private final int[] codeA = new int[4], codeB = new int[4];
    private final List<Integer> inputA = new ArrayList<>(), inputB = new ArrayList<>();
    private long inputADone;
    private final List<Integer> plateOrder = new ArrayList<>(List.of(0, 1, 2, 3)); // urutan jawapan
    private final List<Integer> plateItems = new ArrayList<>(List.of(0, 1, 2, 3)); // rempah pada setiap plat
    private int plateProgress, bridgeLeft;
    private final Set<String> path = new HashSet<>();
    private final long[] chestClick = new long[2];
    private final List<Integer> lockCode = new ArrayList<>();
    private int lockProgress;
    private long lockDeadline;
    private boolean platesDone, beaconsDone, soloPlateA, soloPlateB;
    private final int[] beacon = new int[2], target = new int[2];

    Rooms(Game game) {
        this.game = game;
        this.world = game.world();
    }

    private String cfg(String key) {
        return game.plugin.getConfig().getString("arena." + key);
    }

    private List<String> list(String key) {
        return game.plugin.getConfig().getStringList("arena." + key);
    }

    private Block block(String s) {
        Location l = Cells.parse(world, s);
        return world.getBlockAt(l.getBlockX(), l.getBlockY(), l.getBlockZ());
    }

    private boolean at(Block b, String key) {
        return b.equals(block(cfg(key)));
    }

    // ---------------- persediaan & reset ----------------

    void setup() {
        cleanup();
        for (int i = 0; i < 4; i++) {
            codeA[i] = random.nextInt(4);
            codeB[i] = random.nextInt(4);
        }
        // Bilik 1: mural (jawapan B), papan tanda & buku (jawapan A)
        List<String> mural = list("r1.mural");
        for (int i = 0; i < 4; i++) block(mural.get(i)).setType(TERRA[codeB[i]], false);
        List<Integer> symbolOfColor = new ArrayList<>(List.of(0, 1, 2, 3));
        Collections.shuffle(symbolOfColor);
        List<String> signs = list("r1.signs");
        for (int i = 0; i < 4; i++) {
            if (block(signs.get(i)).getState() instanceof Sign sign) {
                sign.getSide(Side.FRONT).line(0, Text.c("&0&lSimbol " + (i + 1)));
                sign.getSide(Side.FRONT).line(2, Text.c("&0" + SYMBOLS[symbolOfColor.get(codeA[i])]));
                sign.update(true, false);
            }
        }
        StringBuilder key = new StringBuilder("Terjemahan simbol:\n\n");
        for (int c = 0; c < 4; c++) key.append(SYMBOLS[symbolOfColor.get(c)]).append(" = ").append(COLORS[c].substring(2)).append('\n');
        if (block(cfg("r1.lectern")).getState(false) instanceof Lectern lectern) {
            lectern.getInventory().setItem(0, book("Kitab Warna Congkak", key.toString(),
                    "Baca simbol pada papan tanda ikut nombor, sebut warnanya kepada rakan.\n\nKemudian tekan warna yang rakan sebut dan tarik tuas."));
        }
        // Bilik 2: bingkai rempah
        Collections.shuffle(plateOrder);
        Collections.shuffle(plateItems);
        List<String> floor = list("r2.plate-frames"), clues = list("r2.clue-frames");
        for (int i = 0; i < 4; i++) {
            frame(floor.get(i), BlockFace.UP, SPICES[plateItems.get(i)]);
            frame(clues.get(i), BlockFace.NORTH, SPICES[plateItems.get(plateOrder.get(i))]);
        }
        // Bilik 3: laluan rawak 7x7
        int row = random.nextInt(7);
        for (int col = 0; col < 7; col++) {
            path.add(col + ":" + row);
            if (col % 2 == 0 && col < 6) {
                int next = random.nextInt(7);
                for (int r = Math.min(row, next); r <= Math.max(row, next); r++) path.add(col + ":" + r);
                row = next;
            }
        }
        // Bilik 5
        for (int i = 0; i < 2; i++) target[i] = 1 + random.nextInt(3);
        block(cfg("r5.target.A")).setType(WOOL[target[1]], false); // sasaran suar B
        block(cfg("r5.target.B")).setType(WOOL[target[0]], false); // sasaran suar A
        block(cfg("r5.glass.A")).setType(GLASS[0], false);
        block(cfg("r5.glass.B")).setType(GLASS[0], false);
    }

    void cleanup() {
        if (world == null) return;
        for (int i = 1; i <= 4; i++) {
            Material m = Material.valueOf(cfg("gate-material." + i));
            list("gates." + i).forEach(g -> Cells.fill(world, g, m));
        }
        Cells.fill(world, cfg("divider"), Material.GLASS_PANE);
        Cells.fill(world, cfg("r2.bridge"), Material.AIR);
        Location o = game.location("arena.origin");
        if (o == null) return;
        for (int cx = o.getBlockX() >> 4; cx <= (o.getBlockX() + 63) >> 4; cx++)
            for (int cz = o.getBlockZ() >> 4; cz <= (o.getBlockZ() + 27) >> 4; cz++)
                for (Entity e : world.getChunkAt(cx, cz).getEntities())
                    if (e.getScoreboardTags().contains(PUZZLE_TAG)) e.remove();
    }

    private void frame(String pos, BlockFace face, Material item) {
        Location l = Cells.parse(world, pos);
        world.getChunkAt(l);
        try {
            world.spawn(l, ItemFrame.class, f -> {
                f.setFacingDirection(face, true);
                f.setItem(new ItemStack(item), false);
                f.setFixed(true);
                f.setInvulnerable(true);
                f.addScoreboardTag(PUZZLE_TAG);
            });
        } catch (IllegalArgumentException ex) {
            game.plugin.getLogger().warning("Bingkai gagal di " + pos);
        }
    }

    static ItemStack book(String title, String... pages) {
        ItemStack it = new ItemStack(Material.WRITTEN_BOOK);
        BookMeta m = (BookMeta) it.getItemMeta();
        m.title(Component.text(title));
        m.author(Component.text("Tok Aki"));
        for (String page : pages) m.addPages(Component.text(page));
        it.setItemMeta(m);
        return it;
    }

    void openExit(int room) {
        if (room <= 4) list("gates." + room).forEach(g -> Cells.fill(world, g, Material.AIR));
    }

    void enter() {
        game.players().forEach(this::clearGhost);
        if (game.room == 5) Cells.fill(world, cfg("divider"), Material.AIR);
    }

    void announce() {
        game.broadcast(switch (game.room) {
            case 1 -> "&eBilik 1, Serambi: Tekan 4 warna yang rakan anda sebut. B tarik tuas dalam 5 saat.";
            case 2 -> "&eBilik 2, Dapur: A pijak plat rempah ikut lukisan di dinding B.";
            case 3 -> "&eBilik 3, Loteng: A naik ke balkoni. Pandu B melintasi lantai gelap!";
            case 4 -> "&eBilik 4, Bengkel: Klik kanan Peti Kunci Besi serentak.";
            default -> "&eBilik 5, Halaman: Panjat laluan dan pijak kedua-dua plat serentak!";
        });
    }

    // ---------------- interaksi ----------------

    /** Pulangkan true jika interaksi vanila perlu dibatalkan. */
    boolean click(Player p, Block b) {
        Role role = game.roleOf(p);
        if (game.room == 1) {
            int i = list("r1.buttons." + role.name()).indexOf(Cells.format(b.getX(), b.getY(), b.getZ()));
            if (i >= 0) press(p, role, i);
            if (role == Role.B && at(b, "r1.lever")) submit(p);
        } else if (game.room == 2 && role == Role.B && at(b, "r2.lever")) {
            game.advance();
        } else if (game.room == 3 && role == Role.B && at(b, "r3.lever")) {
            game.advance();
        } else if (game.room == 4 && at(b, "r4.chest." + role.name())) {
            chest(p, role);
        } else if (game.room == 5 && platesDone && !beaconsDone && at(b, "r5.button." + role.name())) {
            int i = role.ordinal();
            beacon[i] = (beacon[i] + 1) % 4;
            block(cfg("r5.glass." + role.name())).setType(GLASS[beacon[i]], false);
            p.sendActionBar(Text.c("Warna suar: " + COLORS[beacon[i]]));
            if (beacon[0] == target[0] && beacon[1] == target[1]) {
                beaconsDone = true;
                game.broadcast("&a&lSuar sejajar! Berdiri bersama di Padang Kemenangan.");
                game.sound(Sound.BLOCK_BEACON_ACTIVATE, 1f);
            }
        }
        return b.getState() instanceof Container || b.getType() == Material.ENDER_CHEST;
    }

    private void press(Player p, Role role, int color) {
        List<Integer> in = role == Role.A ? inputA : inputB;
        if (in.size() == 4) in.clear();
        in.add(color);
        p.sendActionBar(Text.c("Input " + in.size() + "/4: " + COLORS[color]));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 0.8f + color * 0.2f);
        if (role == Role.A && in.size() == 4) {
            inputADone = System.currentTimeMillis();
            game.broadcast("&ePemain A sudah siap! B, tarik tuas sekarang.");
        }
    }

    private void submit(Player p) {
        if (inputA.size() < 4 || inputB.size() < 4) {
            Text.send(p, "&cKedua-dua pemain perlu masukkan 4 warna dahulu.");
            return;
        }
        boolean right = matches(inputA, codeA) && matches(inputB, codeB);
        long window = game.solo ? 120 : game.plugin.getConfig().getInt("sync-window-seconds", 5);
        boolean inTime = System.currentTimeMillis() - inputADone <= window * 1000;
        inputA.clear();
        inputB.clear();
        if (!right) game.loseLife("Kod warna salah!");
        else if (!inTime) game.broadcast("&eTidak serentak! Cuba lagi.");
        else game.advance();
    }

    private static boolean matches(List<Integer> in, int[] code) {
        for (int i = 0; i < 4; i++) if (in.get(i) != code[i]) return false;
        return true;
    }

    private void chest(Player p, Role role) {
        long now = System.currentTimeMillis();
        if (game.solo) {
            if (now > lockDeadline) newLock(60);
            openLock(p, role);
            return;
        }
        chestClick[role.ordinal()] = now;
        if (now - chestClick[1 - role.ordinal()] > 3000) {
            Text.send(p, "&eMenunggu rakan... klik peti serentak!");
            return;
        }
        chestClick[0] = chestClick[1] = 0;
        newLock(game.plugin.getConfig().getInt("lock-window-seconds", 10));
        openLock(game.player(Role.A), Role.A);
        openLock(game.player(Role.B), Role.B);
    }

    private void newLock(int seconds) {
        lockCode.clear();
        while (lockCode.size() < 4) {
            int n = 1 + random.nextInt(27);
            if (!lockCode.contains(n)) lockCode.add(n);
        }
        lockProgress = 0;
        lockDeadline = System.currentTimeMillis() + seconds * 1000L;
    }

    private void openLock(Player p, Role role) {
        Gui.Lock holder = new Gui.Lock(role);
        Inventory inv = Bukkit.createInventory(holder, 27, Text.c(role == Role.A ? "&8Nombor Petunjuk" : "&8Peti Kunci Besi"));
        holder.inventory = inv;
        if (role == Role.A) {
            for (int i = 0; i < 4; i++)
                inv.setItem(10 + i * 2, Text.item(Material.PAPER, lockCode.get(i), "&eKunci " + (i + 1) + ": Petak " + lockCode.get(i)));
        } else {
            for (int i = 0; i < 27; i++) inv.setItem(i, Text.item(Material.IRON_NUGGET, i + 1, "&7Petak " + (i + 1)));
        }
        p.openInventory(inv);
    }

    void lockClick(Player p, Role role, int slot, Inventory inv) {
        if (game.room != 4 || role != Role.B || slot < 0 || slot >= 27 || System.currentTimeMillis() > lockDeadline) return;
        if (lockProgress < 4 && lockCode.get(lockProgress) == slot + 1) {
            lockProgress++;
            inv.setItem(slot, Text.item(Material.LIME_DYE, slot + 1, "&aBetul"));
            p.playSound(p.getLocation(), Sound.BLOCK_IRON_TRAPDOOR_OPEN, 1f, 1f + lockProgress * 0.2f);
            if (lockProgress == 4) Bukkit.getScheduler().runTask(game.plugin, () -> { if (game.room == 4) game.advance(); });
        } else {
            lockDeadline = 0;
            Bukkit.getScheduler().runTask(game.plugin, () -> {
                game.players().forEach(Player::closeInventory);
                game.loseLife("Petak kunci salah!");
            });
        }
    }

    // ---------------- pergerakan ----------------

    void move(Player p, Location to) {
        Role role = game.roleOf(p);
        Block b = to.getBlock();
        if (game.room == 2) {
            if (to.getY() < block(cfg("divider-z")).getY() + 3) { // jatuh ke jurang
                back(p, "&cPanas! Cuba lagi.");
            } else if (role == Role.A) plate(list("r2.plates").indexOf(Cells.format(b.getX(), b.getY(), b.getZ())));
        } else if (game.room == 3 && role == Role.B) {
            Block min = block(cfg("r3.grid"));
            int col = b.getX() - min.getX(), r = b.getZ() - min.getZ();
            if (col >= 0 && col < 7 && r >= 0 && r < 7 && !path.contains(col + ":" + r)) back(p, "&cTersasar! Kembali ke permulaan.");
        }
    }

    private void back(Player p, String msg) {
        Bukkit.getScheduler().runTask(game.plugin, () -> {
            if (!game.isPlaying(p)) return;
            p.setFireTicks(0);
            game.teleportToRoom(p);
            p.sendActionBar(Text.c(msg));
        });
    }

    private void plate(int index) {
        if (index < 0 || bridgeLeft > 0) return;
        int pos = plateOrder.indexOf(index);
        if (pos < plateProgress) return; // sudah dipijak dengan betul
        if (pos == plateProgress) {
            plateProgress++;
            game.sound(Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f + plateProgress * 0.2f);
            if (plateProgress == 4) {
                bridgeLeft = game.plugin.getConfig().getInt("bridge-seconds", 30);
                Cells.fill(world, cfg("r2.bridge"), Material.SPRUCE_PLANKS);
                game.broadcast("&aJambatan terbentang! Pemain B, cepat seberang (" + bridgeLeft + " saat).");
            }
        } else {
            plateProgress = 0;
            game.loseLife("Turutan rempah salah!");
        }
    }

    // ---------------- masa ----------------

    /** Setiap 5 tick. */
    void tick() {
        if (game.room != 5) return;
        Player a = game.player(Role.A), b = game.player(Role.B);
        if (!platesDone) {
            boolean onA = a != null && at(a.getLocation().getBlock(), "r5.plate.A");
            boolean onB = b != null && at(b.getLocation().getBlock(), "r5.plate.B");
            soloPlateA |= onA;
            soloPlateB |= onB;
            if (game.solo ? soloPlateA && soloPlateB : onA && onB) {
                platesDone = true;
                game.broadcast("&aPlat diaktifkan! Tekan butang suar untuk tukar warna.");
                game.sound(Sound.BLOCK_BEACON_POWER_SELECT, 1f);
            }
        } else if (beaconsDone) {
            List<Block> padang = Cells.region(world, cfg("r5.padang"));
            if (game.players().stream().allMatch(p -> padang.contains(p.getLocation().getBlock()))) game.advance();
        }
    }

    void everySecond() {
        if (bridgeLeft > 0 && --bridgeLeft == 0 && game.room == 2) {
            Cells.fill(world, cfg("r2.bridge"), Material.AIR);
            plateProgress = 0;
            game.broadcast("&eJambatan ditarik semula. A, pijak plat sekali lagi.");
        }
        if (game.room == 3) ghost(true);
        if (game.room == 4 && lockDeadline > 0 && System.currentTimeMillis() > lockDeadline) {
            lockDeadline = 0;
            game.players().forEach(Player::closeInventory);
            game.broadcast("&eMasa kunci tamat. Klik peti sekali lagi.");
        }
    }

    /** Laluan bercahaya hanya dihantar kepada Pemain A (blok maya). */
    private void ghost(boolean show) {
        Player a = game.player(Role.A);
        if (a != null) sendPath(a, show);
    }

    private void sendPath(Player p, boolean show) {
        Block min = block(cfg("r3.grid"));
        for (String cell : path) {
            String[] s = cell.split(":");
            Block b = min.getRelative(Integer.parseInt(s[0]), 0, Integer.parseInt(s[1]));
            p.sendBlockChange(b.getLocation(), show ? Material.SEA_LANTERN.createBlockData() : b.getBlockData());
        }
    }

    void clearGhost(Player p) {
        if (!path.isEmpty()) sendPath(p, false);
    }
}
