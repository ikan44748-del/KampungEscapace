package my.kampung.escape;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

public final class KampungEscape extends JavaPlugin implements TabCompleter {
    Game game;
    MapBuilder builder;
    Gui gui;
    boolean testMode;
    final Set<UUID> queue = new LinkedHashSet<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        game = new Game(this);
        builder = new MapBuilder(this);
        gui = new Gui(this);
        getServer().getPluginManager().registerEvents(new GameListener(this), this);
        getCommand("escape").setTabCompleter(this);
    }

    @Override
    public void onDisable() {
        if (game != null) game.stop(null);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Arahan ini untuk pemain sahaja.");
            return true;
        }
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "join" -> {
                queue.add(p.getUniqueId());
                Text.send(p, "&aAnda masuk giliran (" + queue.size() + " pemain).");
                var lobby = game.location("arena.lobby");
                if (lobby != null && !game.isPlaying(p)) p.teleport(lobby);
            }
            case "leave" -> {
                queue.remove(p.getUniqueId());
                if (game.isPlaying(p)) game.stop("&e" + p.getName() + " keluar. Permainan ditamatkan.");
                else Text.send(p, "&eAnda keluar dari giliran.");
            }
            case "hint" -> game.hint(p);
            default -> admin(p, sub, args);
        }
        return true;
    }

    private void admin(Player p, String sub, String[] args) {
        if (!p.hasPermission("kampungescape.admin")) {
            Text.send(p, "&e/escape join &7| &e/escape leave &7| &e/escape hint");
            return;
        }
        switch (sub) {
            case "admin" -> gui.openAdmin(p);
            case "buildmap" -> builder.build(p);
            case "undomap" -> builder.undo(p);
            case "start" -> {
                if (args.length >= 3) {
                    Player a = Bukkit.getPlayerExact(args[1]), b = Bukkit.getPlayerExact(args[2]);
                    if (a == null || b == null || a.equals(b)) Text.send(p, "&cPerlu 2 pemain berbeza yang online.");
                    else game.start(p, a, b);
                } else startFromQueue(p);
            }
            case "stop" -> game.stop("&cAdmin menamatkan permainan.");
            case "skip" -> game.skip(p);
            case "swap" -> game.swap(p);
            case "setlobby" -> setLobby(p);
            default -> Text.send(p, "&6/escape <join|leave|hint|admin|buildmap|undomap|start [A B]|stop|skip|swap|setlobby>");
        }
    }

    void startFromQueue(Player admin) {
        if (testMode) {
            game.start(admin, admin, admin);
            return;
        }
        queue.removeIf(id -> Bukkit.getPlayer(id) == null);
        List<UUID> q = new ArrayList<>(queue);
        if (q.size() < 2) {
            Text.send(admin, "&cPerlu 2 pemain dalam giliran (/escape join) atau guna /escape start <A> <B>.");
            return;
        }
        game.start(admin, Bukkit.getPlayer(q.get(0)), Bukkit.getPlayer(q.get(1)));
    }

    void setLobby(Player p) {
        getConfig().set("arena.lobby", Cells.format(p.getLocation()));
        saveConfig();
        Text.send(p, "&aLobi utama disimpan.");
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String alias, String[] args) {
        if (args.length != 1) return null;
        List<String> all = s.hasPermission("kampungescape.admin")
                ? List.of("join", "leave", "hint", "admin", "buildmap", "undomap", "start", "stop", "skip", "swap", "setlobby")
                : List.of("join", "leave", "hint");
        return all.stream().filter(x -> x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }
}
