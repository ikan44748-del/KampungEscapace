package my.kampung.escape;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;

final class Text {
    static Component c(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    static void send(CommandSender to, String s) {
        to.sendMessage(c("&6[Tok Aki] &r" + s));
    }

    static void title(Player p, String title, String sub) {
        p.showTitle(Title.title(c(title), c(sub)));
    }

    static ItemStack item(Material m, int amount, String name, String... lore) {
        ItemStack it = new ItemStack(m, amount);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(c(name));
        meta.lore(Arrays.stream(lore).map(Text::c).toList());
        it.setItemMeta(meta);
        return it;
    }
}
