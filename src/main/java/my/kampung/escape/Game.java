package my.kampung.escape;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import org.bukkit.*;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.*;

import java.util.*;

/** Satu sesi permainan: pemain, masa, nyawa, papan skor, kemajuan bilik. */
final class Game {
    enum Role { A, B }

    private record Snapshot(Location loc, ItemStack[] items, GameMode mode, Scoreboard board, double health, int food) {}

    final KampungEscape plugin;
    boolean active, finished, solo;
    Role soloRole = Role.A;
    int room, lives, hints;
    private int remaining, elapsed, quarter;
    private Player a, b;
    private World world;
    private BukkitTask task;
    Rooms rooms;
    private final Map<UUID, Snapshot> saved = new HashMap<>();

    Game(KampungEscape plugin) {
        this.plugin = plugin;
    }

    World world() {
        return world;
    }

    Location location(String path) {
        String s = plugin.getConfig().getString(path);
        World w = Bukkit.getWorld(plugin.getConfig().getString("arena.world", "world"));
        return s == null || w == null ? null : Cells.parse(w, s);
    }

    List<Player> players() {
        if (!active) return List.of();
        return solo ? List.of(a) : List.of(a, b);
    }

    boolean isPlaying(Player p) {
        return players().contains(p);
    }

    Role roleOf(Player p) {
        if (solo) return soloRole;
        return p.equals(a) ? Role.A : Role.B;
    }

    Player player(Role r) {
        if (solo) return soloRole == r ? a : null;
        return r == Role.A ? a : b;
    }

    void broadcast(String msg) {
        players().forEach(p -> Text.send(p, msg));
    }

    void sound(Sound s, float pitch) {
        players().forEach(p -> p.playSound(p.getLocation(), s, 1f, pitch));
    }

    void start(Player admin, Player pa, Player pb) {
        if (active) { Text.send(admin, "&cPermainan sedang berjalan."); return; }
        if (plugin.builder.busy()) { Text.send(admin, "&cPeta sedang dibina."); return; }
        World w = Bukkit.getWorld(plugin.getConfig().getString("arena.world", ""));
        if (w == null || !plugin.getConfig().isConfigurationSection("arena.gates")) {
            Text.send(admin, "&cTiada peta. Guna /escape buildmap dahulu.");
            return;
        }
        world = w;
        a = pa;
        b = pb;
        solo = pa.equals(pb);
        soloRole = Role.A;
        active = true;
        finished = false;
        room = 1;
        lives = 3;
        hints = 0;
        elapsed = 0;
        quarter = 0;
        remaining = plugin.getConfig().getInt("minutes", 15) * 60;
        rooms = new Rooms(this);
        rooms.setup();
        for (Player p : players()) {
            saved.put(p.getUniqueId(), new Snapshot(p.getLocation(), p.getInventory().getContents(),
                    p.getGameMode(), p.getScoreboard(), p.getHealth(), p.getFoodLevel()));
            p.closeInventory();
            p.getInventory().clear();
            p.setGameMode(GameMode.ADVENTURE);
            p.setFoodLevel(20);
            p.getInventory().setItem(0, Text.item(Material.BLAZE_ROD, 1, "&e&lTunjuk Lokasi", "&7Klik kanan untuk tunjuk"));
            p.getInventory().setItem(8, Rooms.book("Buku Petunjuk Tok Aki",
                    "Misteri Rumah Tok Aki\n\nAnda terpisah tetapi boleh nampak satu sama lain. Berbincanglah!",
                    "Taip /escape hint untuk petunjuk (3 sahaja, +30 saat setiap satu).\n\nSalah teka = hilang 1 nyawa."));
            teleportToRoom(p);
            Text.title(p, "&6&lMisteri Rumah Tok Aki", "&eAnda Pemain " + roleOf(p));
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 5L, 5L);
        updateBoard();
        rooms.announce();
    }

    private void tick() {
        if (finished) return;
        rooms.tick();
        if (!active || finished || ++quarter % 4 != 0) return;
        elapsed++;
        remaining--;
        rooms.everySecond();
        if (remaining <= 0) { fail("Masa sudah tamat!"); return; }
        if (remaining == 60 || remaining <= 10) sound(Sound.BLOCK_NOTE_BLOCK_HAT, 1.5f);
        updateBoard();
    }

    void teleportToRoom(Player p) {
        Location l = location("arena.spawns." + room + "." + roleOf(p).name());
        if (l != null) p.teleport(l);
    }

    void loseLife(String reason) {
        if (!active || finished) return;
        lives--;
        players().forEach(p -> {
            p.playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.7f, 1f);
            p.playSound(p.getLocation(), Sound.BLOCK_BELL_USE, 1f, 0.6f);
        });
        broadcast("&c" + reason + " Nyawa berbaki: " + Math.max(lives, 0));
        updateBoard();
        if (lives <= 0) fail("Semua nyawa habis!");
    }

    private void fail(String reason) {
        finished = true;
        players().forEach(p -> {
            p.closeInventory();
            Text.title(p, "&4&lGAGAL", "&c" + reason);
        });
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (finished) stop(null); }, 100L);
    }

    /** Selesaikan bilik semasa. */
    void advance() {
        if (!active || finished) return;
        if (room >= 5) { win(); return; }
        rooms.openExit(room);
        players().forEach(Player::closeInventory);
        room++;
        rooms.enter();
        sound(Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f);
        players().forEach(p -> Text.title(p, "&a&lBilik " + room + "/5", "&ePintu sudah terbuka!"));
        rooms.announce();
        updateBoard();
    }

    void skip(Player admin) {
        if (!active || finished) { Text.send(admin, "&cTiada permainan."); return; }
        boolean last = room >= 5;
        advance();
        if (!last) players().forEach(this::teleportToRoom);
    }

    void swap(Player p) {
        if (!active || !solo || !p.equals(a)) { Text.send(p, "&cSwap hanya dalam Mod Ujian solo."); return; }
        rooms.clearGhost(p);
        p.closeInventory();
        soloRole = soloRole == Role.A ? Role.B : Role.A;
        teleportToRoom(p);
        Text.send(p, "&eKini anda Pemain " + soloRole);
        updateBoard();
    }

    void hint(Player p) {
        if (!isPlaying(p) || finished) { Text.send(p, "&cAnda tidak sedang bermain."); return; }
        if (hints >= 3) { Text.send(p, "&cSemua 3 petunjuk sudah digunakan."); return; }
        hints++;
        remaining = Math.max(1, remaining - 30);
        elapsed += 30;
        broadcast("&d&lPetunjuk " + hints + "/3: &f" + Rooms.HINTS[room - 1]);
        updateBoard();
    }

    private void win() {
        finished = true;
        String rank = hints == 0 && lives >= 2 && elapsed <= plugin.getConfig().getInt("rank-s-seconds", 480) ? "&6S"
                : elapsed <= plugin.getConfig().getInt("rank-a-seconds", 720) ? "&bA" : "&aB";
        players().forEach(p -> Text.title(p, "&6&lKEMENANGAN!", "&fPangkat " + rank + " &f| Masa " + clock(elapsed)));
        broadcast("&aTahniah! Masa (termasuk penalti): " + clock(elapsed) + ", Pangkat " + rank);
        for (int i = 0; i < 8; i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> players().forEach(p -> {
                Firework f = p.getWorld().spawn(p.getLocation().add(Math.random() * 4 - 2, 1, Math.random() * 4 - 2), Firework.class);
                FireworkMeta m = f.getFireworkMeta();
                m.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.BALL_LARGE)
                        .withColor(Color.YELLOW, Color.LIME).withFade(Color.RED).build());
                m.setPower(1);
                f.setFireworkMeta(m);
            }), i * 15L);
        }
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (finished) stop(null); }, 200L);
    }

    /** Tamatkan sesi, reset peta, pulihkan pemain. Selamat dipanggil berulang kali. */
    void stop(String message) {
        if (!active) return;
        List<Player> list = players();
        if (task != null) task.cancel();
        list.forEach(rooms::clearGhost);
        rooms.cleanup();
        active = false;
        finished = false;
        Location lobby = location("arena.lobby");
        for (Player p : list) {
            p.closeInventory();
            Snapshot s = saved.remove(p.getUniqueId());
            if (s == null) continue;
            p.getInventory().setContents(s.items());
            p.setGameMode(s.mode());
            p.setScoreboard(s.board());
            p.setHealth(s.health());
            p.setFoodLevel(s.food());
            p.setFireTicks(0);
            p.teleport(lobby != null ? lobby : s.loc());
            if (message != null) Text.send(p, message);
        }
    }

    void restoreLives() {
        lives = 3;
        if (active) { updateBoard(); broadcast("&dNyawa dipulihkan (3/3)."); }
    }

    void setMinutes(int minutes) {
        plugin.getConfig().set("minutes", minutes);
        plugin.saveConfig();
        if (active) { remaining = Math.max(1, minutes * 60 - elapsed); updateBoard(); }
    }

    private static String clock(int s) {
        return String.format("%02d:%02d", s / 60, s % 60);
    }

    void updateBoard() {
        for (Player p : players()) {
            Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
            Objective o = board.registerNewObjective("ke", Criteria.DUMMY, Text.c("&6&lRumah Tok Aki"));
            o.setDisplaySlot(DisplaySlot.SIDEBAR);
            o.numberFormat(NumberFormat.blank());
            String[] lines = {
                    "&eBilik Semasa: &fBilik " + room + "/5",
                    "&eMasa Tinggal: &f" + clock(Math.max(remaining, 0)),
                    "&eNyawa Bersama: &c" + "❤".repeat(Math.max(lives, 0)) + "&8" + "❤".repeat(3 - Math.max(lives, 0)),
                    "&ePetunjuk Digunakan: &f" + hints + "/3",
                    "&ePeranan: &a" + (roleOf(p) == Role.A ? "Pemain A - Kiri" : "Pemain B - Kanan")
            };
            for (int i = 0; i < lines.length; i++) {
                Score score = o.getScore("line" + i);
                score.setScore(lines.length - i);
                score.customName(Text.c(lines[i]));
            }
            p.setScoreboard(board);
        }
    }
}
