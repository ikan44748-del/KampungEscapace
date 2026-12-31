package my.kampung.escape;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;

final class GameListener implements Listener {
    private final KampungEscape plugin;
    private final Map<UUID, Long> pingCooldown = new HashMap<>();

    GameListener(KampungEscape plugin) {
        this.plugin = plugin;
    }

    private Game game() {
        return plugin.game;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (!game().isPlaying(p) || e.getHand() != EquipmentSlot.HAND) return;
        boolean right = e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        if (!right) return;
        if (e.getItem() != null && e.getItem().getType() == Material.BLAZE_ROD) {
            ping(p);
            // masih boleh guna butang sambil memegang rod
        }
        Block b = e.getClickedBlock();
        if (b != null && !game().finished && game().rooms.click(p, b)) e.setCancelled(true);
    }

    private void ping(Player p) {
        long now = System.currentTimeMillis();
        if (now - pingCooldown.getOrDefault(p.getUniqueId(), 0L) < 1000) return;
        pingCooldown.put(p.getUniqueId(), now);
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        RayTraceResult hit = p.getWorld().rayTraceBlocks(eye, dir, 40);
        double length = hit == null ? 20 : hit.getHitPosition().distance(eye.toVector());
        for (Player viewer : game().players()) {
            for (double d = 1; d < length; d += 0.4)
                viewer.spawnParticle(Particle.END_ROD, eye.clone().add(dir.clone().multiply(d)), 1, 0, 0, 0, 0);
            Location end = eye.clone().add(dir.clone().multiply(length));
            viewer.spawnParticle(Particle.END_ROD, end, 25, 0.2, 0.2, 0.2, 0.01);
            viewer.playSound(end, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.4f);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!game().isPlaying(e.getPlayer()) || game().finished || !e.hasChangedBlock()) return;
        game().rooms.move(e.getPlayer(), e.getTo());
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Object holder = e.getInventory().getHolder();
        if (holder instanceof Gui.Admin) {
            e.setCancelled(true);
            if (e.getInventory().equals(e.getClickedInventory())) {
                int slot = e.getRawSlot();
                Bukkit.getScheduler().runTask(plugin, () -> plugin.gui.adminClick(p, slot));
            }
        } else if (holder instanceof Gui.Lock lock) {
            e.setCancelled(true);
            if (game().isPlaying(p) && e.getClickedInventory() == e.getInventory())
                game().rooms.lockClick(p, lock.role, e.getRawSlot(), e.getInventory());
        } else if (game().isPlaying(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        Object h = e.getInventory().getHolder();
        if (h instanceof Gui.Admin || h instanceof Gui.Lock) e.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        if (game().isPlaying(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent e) {
        if (game().isPlaying(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onLectern(PlayerTakeLecternBookEvent e) {
        if (game().isPlaying(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && game().isPlaying(p)) e.setCancelled(true);
        else if (e.getEntity().getScoreboardTags().stream().anyMatch(t -> t.startsWith("ke_"))) e.setCancelled(true);
    }

    @EventHandler
    public void onFood(FoodLevelChangeEvent e) {
        if (e.getEntity() instanceof Player p && game().isPlaying(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onHanging(HangingBreakEvent e) {
        if (e.getEntity().getScoreboardTags().stream().anyMatch(t -> t.startsWith("ke_"))) e.setCancelled(true);
    }

    @EventHandler
    public void onArmorStand(PlayerArmorStandManipulateEvent e) {
        if (e.getRightClicked().getScoreboardTags().contains(MapBuilder.TAG)) e.setCancelled(true);
    }

    @EventHandler
    public void onEntityClick(PlayerInteractEntityEvent e) {
        if (game().isPlaying(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.queue.remove(e.getPlayer().getUniqueId());
        if (game().isPlaying(e.getPlayer()))
            game().stop("&eRakan anda keluar. Permainan ditamatkan.");
    }
}
