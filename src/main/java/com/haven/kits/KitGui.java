package com.haven.kits;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class KitGui implements Listener {

    private static final int ITEM_SLOTS = 45;   // slots 0-44 hold kit items
    private static final int SLOT_COOLDOWN = 47;
    private static final int SLOT_INFO = 49;
    private static final int SLOT_ONCE = 51;

    private final HavenKits plugin;

    public KitGui(HavenKits plugin) {
        this.plugin = plugin;
    }

    static class EditorHolder implements InventoryHolder {
        final String kit;
        Inventory inv;
        EditorHolder(String kit) { this.kit = kit; }
        @Override public Inventory getInventory() { return inv; }
    }

    static class MenuHolder implements InventoryHolder {
        final List<String> kits;
        Inventory inv;
        MenuHolder(List<String> kits) { this.kits = kits; }
        @Override public Inventory getInventory() { return inv; }
    }

    private ItemStack named(Material mat, String name, String... lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(plugin.color(name));
            List<String> l = new ArrayList<>();
            for (String line : Arrays.asList(lore)) l.add(plugin.color(line));
            meta.setLore(l);
            item.setItemMeta(meta);
        }
        return item;
    }

    // ---------- player menu ----------

    public void openMenu(Player p) {
        List<String> kits = plugin.kitNames().stream()
                .filter(k -> plugin.hasKitAccess(p, k))
                .collect(java.util.stream.Collectors.toList());
        int size = Math.max(9, Math.min(54, ((kits.size() + 8) / 9) * 9));
        MenuHolder holder = new MenuHolder(kits);
        Inventory inv = Bukkit.createInventory(holder, size, "Kits");
        holder.inv = inv;

        for (int i = 0; i < kits.size() && i < size; i++) {
            String k = kits.get(i);
            List<ItemStack> items = plugin.getKitItems(k);
            Material icon = items.isEmpty() ? Material.CHEST : items.get(0).getType();
            long rem = plugin.cooldownRemaining(p, k);
            String status;
            if (rem < 0) status = "&cAlready claimed";
            else if (rem > 0) status = "&cReady in " + plugin.formatTime(rem);
            else status = "&aClick to claim";
            inv.setItem(i, named(icon, "&b" + k, "&7" + items.size() + " item stack(s)", status));
        }
        p.openInventory(inv);
    }

    // ---------- admin editor ----------

    public void openEditor(Player p, String kit) {
        EditorHolder holder = new EditorHolder(kit);
        Inventory inv = Bukkit.createInventory(holder, 54, "Edit Kit: " + kit);
        holder.inv = inv;

        List<ItemStack> items = plugin.getKitItems(kit);
        for (int i = 0; i < items.size() && i < ITEM_SLOTS; i++) {
            inv.setItem(i, items.get(i));
        }
        if (items.size() > ITEM_SLOTS) {
            p.sendMessage(ChatColor.RED + "This kit has more than " + ITEM_SLOTS + " stacks; extras won't be shown or kept.");
        }

        ItemStack filler = named(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = ITEM_SLOTS; i < 54; i++) inv.setItem(i, filler);
        inv.setItem(SLOT_INFO, named(Material.PAPER, "&eEditing: &b" + kit,
                "&7Put items in the top area.",
                "&7Closing this menu saves the kit."));
        refreshControls(inv, kit);
        p.openInventory(inv);
    }

    private void refreshControls(Inventory inv, String kit) {
        long cd = plugin.getConfig().getLong("kits." + kit + ".cooldown", 0);
        boolean once = plugin.getConfig().getBoolean("kits." + kit + ".once", false);
        inv.setItem(SLOT_COOLDOWN, named(Material.CLOCK, "&eCooldown: &f" + plugin.formatTime(cd * 1000L),
                "&7Left click: &f+1 hour",
                "&7Right click: &f-1 hour",
                "&7Shift + left: &f+1 day",
                "&7Shift + right: &f-1 day",
                "&7Middle click: &fno cooldown"));
        inv.setItem(SLOT_ONCE, named(once ? Material.ENDER_EYE : Material.ENDER_PEARL,
                "&eClaim only once: " + (once ? "&aYes" : "&cNo"),
                "&7Click to toggle"));
    }

    private void handleControlClick(EditorHolder h, InventoryClickEvent e) {
        String path = "kits." + h.kit;
        int slot = e.getRawSlot();

        if (slot == SLOT_COOLDOWN) {
            long cd = plugin.getConfig().getLong(path + ".cooldown", 0);
            ClickType t = e.getClick();
            if (t == ClickType.MIDDLE) cd = 0;
            else if (t == ClickType.SHIFT_LEFT) cd += 86400;
            else if (t == ClickType.SHIFT_RIGHT) cd -= 86400;
            else if (t == ClickType.LEFT) cd += 3600;
            else if (t == ClickType.RIGHT) cd -= 3600;
            plugin.getConfig().set(path + ".cooldown", Math.max(0, cd));
            plugin.saveConfig();
        } else if (slot == SLOT_ONCE) {
            boolean once = plugin.getConfig().getBoolean(path + ".once", false);
            plugin.getConfig().set(path + ".once", !once);
            plugin.saveConfig();
        } else {
            return;
        }
        refreshControls(h.inv, h.kit);
    }

    // ---------- events ----------

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();

        if (top.getHolder() instanceof MenuHolder mh) {
            e.setCancelled(true);
            int slot = e.getRawSlot();
            if (slot >= 0 && slot < top.getSize() && slot < mh.kits.size()
                    && e.getWhoClicked() instanceof Player p) {
                String kit = mh.kits.get(slot);
                p.closeInventory();
                plugin.giveKit(p, kit);
            }
            return;
        }

        if (top.getHolder() instanceof EditorHolder eh) {
            int slot = e.getRawSlot();
            if (slot >= ITEM_SLOTS && slot < 54) {
                e.setCancelled(true);
                handleControlClick(eh, e);
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (top.getHolder() instanceof MenuHolder) {
            e.setCancelled(true);
            return;
        }
        if (top.getHolder() instanceof EditorHolder) {
            for (int slot : e.getRawSlots()) {
                if (slot >= ITEM_SLOTS && slot < 54) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof EditorHolder h)) return;

        List<ItemStack> list = new ArrayList<>();
        for (int i = 0; i < ITEM_SLOTS; i++) {
            ItemStack it = e.getInventory().getItem(i);
            if (it != null && !it.getType().isAir()) list.add(it.clone());
        }
        plugin.getConfig().set("kits." + h.kit + ".contents", list);
        plugin.getConfig().set("kits." + h.kit + ".items", null);
        plugin.saveConfig();

        e.getPlayer().sendMessage(ChatColor.GREEN + "Saved " + list.size() + " item stack(s) to kit '" + h.kit + "'.");
    }
}
