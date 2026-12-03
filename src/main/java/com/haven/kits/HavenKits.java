package com.haven.kits;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Registry;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

public class HavenKits extends JavaPlugin implements CommandExecutor, TabCompleter {

    private File dataFile;
    private FileConfiguration data;
    private KitGui gui;

    private final Map<String, KitCommand> kitCommands = new HashMap<>();
    private static final List<String> SUBCOMMANDS = List.of("create", "edit", "delete", "reset", "reload", "list", "use", "admin", "bypass");

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadData();
        gui = new KitGui(this);
        Bukkit.getPluginManager().registerEvents(gui, this);
        if (getCommand("kit") != null) {
            getCommand("kit").setExecutor(this);
            getCommand("kit").setTabCompleter(this);
        }
        syncKitCommands();
        getLogger().info("HavenKits enabled with " + kitNames().size() + " kit(s).");
    }

    @Override
    public void onDisable() {
        unregisterKitCommands(Bukkit.getCommandMap());
    }

    // ---------- per-kit commands (/<kitname>) ----------

    /** A command whose name is the kit's name, e.g. /haven or /starter. */
    private class KitCommand extends Command {
        private final String kit;

        KitCommand(String kit) {
            super(kit);
            this.kit = kit;
            setDescription("Claim the " + kit + " kit");
            setUsage("/" + kit);
        }

        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Only players can claim kits.");
                return true;
            }
            if (!player.hasPermission("havenkits.use")) {
                msg(player, "no-permission");
                return true;
            }
            giveKit(player, kit);
            return true;
        }

        @Override
        public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
            return new ArrayList<>();
        }
    }

    /** Make the registered commands match the kits in config. */
    void syncKitCommands() {
        CommandMap map = Bukkit.getCommandMap();
        unregisterKitCommands(map);
        for (String kit : kitNames()) {
            if (map.getCommand(kit) != null) {
                getLogger().warning("Can't make /" + kit + " because another command already uses that name. "
                        + "The kit still works with /kit " + kit);
                continue;
            }
            KitCommand cmd = new KitCommand(kit);
            map.register("havenkits", cmd);
            kitCommands.put(kit, cmd);
        }
        for (Player p : Bukkit.getOnlinePlayers()) p.updateCommands();
    }

    private void unregisterKitCommands(CommandMap map) {
        for (KitCommand cmd : kitCommands.values()) {
            cmd.unregister(map);
            map.getKnownCommands().values().removeIf(c -> c == cmd);
        }
        kitCommands.clear();
    }

    private void loadData() {
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
    }

    private void saveData() {
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().severe("Could not save data.yml: " + e.getMessage());
        }
    }

    // ---------- helpers ----------

    List<String> kitNames() {
        ConfigurationSection kits = getConfig().getConfigurationSection("kits");
        return kits == null ? new ArrayList<>() : new ArrayList<>(kits.getKeys(false));
    }

    /** Permission needed for a kit: the kit's own "permission" if set, otherwise havenkits.<kitname>. */
    String kitPermission(String kit) {
        String custom = getConfig().getString("kits." + kit + ".permission", "");
        return (custom == null || custom.isEmpty()) ? "havenkits." + kit : custom;
    }

    boolean hasKitAccess(CommandSender who, String kit) {
        return who.hasPermission(kitPermission(kit));
    }

    String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    void msg(CommandSender to, String key, Map<String, String> vars) {
        String text = getConfig().getString("messages." + key, key);
        for (Map.Entry<String, String> e : vars.entrySet()) {
            text = text.replace("%" + e.getKey() + "%", e.getValue());
        }
        to.sendMessage(color(getConfig().getString("messages.prefix", "") + text));
    }

    void msg(CommandSender to, String key) {
        msg(to, key, new HashMap<>());
    }

    String formatTime(long ms) {
        long s = ms / 1000;
        if (s <= 0) return "None";
        long d = s / 86400, h = (s % 86400) / 3600, m = (s % 3600) / 60, sec = s % 60;
        StringBuilder sb = new StringBuilder();
        if (d > 0) sb.append(d).append("d ");
        if (h > 0) sb.append(h).append("h ");
        if (m > 0) sb.append(m).append("m ");
        if (sec > 0 && d == 0 && h == 0) sb.append(sec).append("s");
        return sb.toString().trim();
    }

    // ---------- kit storage ----------

    /** Items of a kit. Uses GUI-saved "contents" if present, else the hand-written "items" list. */
    List<ItemStack> getKitItems(String kit) {
        List<ItemStack> out = new ArrayList<>();
        ConfigurationSection s = getConfig().getConfigurationSection("kits." + kit);
        if (s == null) return out;
        if (s.isList("contents")) {
            List<?> list = s.getList("contents");
            if (list != null) {
                for (Object o : list) {
                    if (o instanceof ItemStack it) out.add(it.clone());
                }
            }
            return out;
        }
        for (Map<?, ?> raw : s.getMapList("items")) {
            ItemStack item = buildItem(raw);
            if (item != null) out.add(item);
        }
        return out;
    }

    boolean kitExists(String kit) {
        return getConfig().getConfigurationSection("kits." + kit) != null;
    }

    void createKit(String kit) {
        getConfig().set("kits." + kit + ".cooldown", 0);
        getConfig().set("kits." + kit + ".once", false);
        getConfig().set("kits." + kit + ".permission", "");
        getConfig().set("kits." + kit + ".contents", new ArrayList<ItemStack>());
        saveConfig();
    }

    void deleteKit(String kit) {
        getConfig().set("kits." + kit, null);
        saveConfig();
    }

    private ItemStack buildItem(Map<?, ?> raw) {
        Object matObj = raw.get("material");
        if (matObj == null) return null;
        Material mat = Material.matchMaterial(String.valueOf(matObj));
        if (mat == null || mat.isAir()) {
            getLogger().warning("Unknown material in config: " + matObj);
            return null;
        }
        int amount = raw.get("amount") instanceof Number n ? n.intValue() : 1;
        ItemStack item = new ItemStack(mat, Math.max(1, amount));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        if (raw.get("name") != null) {
            meta.setDisplayName(color(String.valueOf(raw.get("name"))));
        }
        if (raw.get("lore") instanceof List<?> lore) {
            meta.setLore(lore.stream().map(l -> color(String.valueOf(l))).collect(Collectors.toList()));
        }
        if (raw.get("enchants") instanceof List<?> enchants) {
            for (Object o : enchants) {
                String[] parts = String.valueOf(o).split(":");
                Enchantment ench = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(parts[0].toLowerCase(Locale.ROOT)));
                if (ench == null) {
                    getLogger().warning("Unknown enchantment in config: " + parts[0]);
                    continue;
                }
                int level = 1;
                if (parts.length > 1) {
                    try { level = Integer.parseInt(parts[1]); } catch (NumberFormatException ignored) {}
                }
                meta.addEnchant(ench, level, true);
            }
        }
        item.setItemMeta(meta);
        return item;
    }

    // ---------- claiming ----------

    /** -1 = already claimed (once-only kit), 0 = ready, >0 = milliseconds left. */
    long cooldownRemaining(Player player, String kitName) {
        ConfigurationSection kit = getConfig().getConfigurationSection("kits." + kitName);
        if (kit == null || player.hasPermission("havenkits.bypass")) return 0;
        String uuid = player.getUniqueId().toString();
        if (kit.getBoolean("once", false) && data.getBoolean("claimed." + uuid + "." + kitName, false)) {
            return -1;
        }
        long cooldownMs = kit.getLong("cooldown", 0) * 1000L;
        long last = data.getLong("cooldowns." + uuid + "." + kitName, 0L);
        long remaining = last + cooldownMs - System.currentTimeMillis();
        return (cooldownMs > 0 && remaining > 0) ? remaining : 0;
    }

    void giveKit(Player player, String kitName) {
        ConfigurationSection kit = getConfig().getConfigurationSection("kits." + kitName);
        Map<String, String> vars = new HashMap<>();
        vars.put("kit", kitName);

        if (kit == null) {
            msg(player, "unknown-kit");
            return;
        }

        if (!hasKitAccess(player, kitName)) {
            msg(player, "no-permission");
            return;
        }

        long remaining = cooldownRemaining(player, kitName);
        if (remaining < 0) {
            msg(player, "once", vars);
            return;
        }
        if (remaining > 0) {
            vars.put("time", formatTime(remaining));
            msg(player, "cooldown", vars);
            return;
        }

        boolean dropped = false;
        for (ItemStack item : getKitItems(kitName)) {
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
            for (ItemStack extra : leftover.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), extra);
                dropped = true;
            }
        }

        String uuid = player.getUniqueId().toString();
        data.set("cooldowns." + uuid + "." + kitName, System.currentTimeMillis());
        data.set("claimed." + uuid + "." + kitName, true);
        saveData();

        msg(player, "received", vars);
        if (dropped) msg(player, "inventory-full");
    }

    // ---------- /kit command ----------

    private void say(CommandSender to, String text) {
        to.sendMessage(color(getConfig().getString("messages.prefix", "") + text));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p && p.hasPermission("havenkits.use")) {
                gui.openMenu(p);
            } else {
                say(sender, "Usage: /kit <name>");
            }
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("list")) {
            List<String> visible = kitNames().stream().filter(k -> hasKitAccess(sender, k)).collect(Collectors.toList());
            say(sender, visible.isEmpty() ? "&7You don't have access to any kits." : "Kits: &b" + String.join("&7, &b", visible));
            return true;
        }

        if (SUBCOMMANDS.contains(sub)) {
            if (!sender.hasPermission("havenkits.admin")) {
                msg(sender, "no-permission");
                return true;
            }
            return adminCommand(sender, sub, args);
        }

        // /kit <name>
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can claim kits.");
            return true;
        }
        if (!player.hasPermission("havenkits.use")) {
            msg(player, "no-permission");
            return true;
        }
        giveKit(player, sub);
        return true;
    }

    private boolean adminCommand(CommandSender sender, String sub, String[] args) {
        if (sub.equals("reload")) {
            reloadConfig();
            syncKitCommands();
            msg(sender, "reloaded");
            return true;
        }

        if (sub.equals("reset")) {
            if (args.length < 3) {
                say(sender, "&cUsage: /kit reset <player> <kit>");
                return true;
            }
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
            String kit = args[2].toLowerCase(Locale.ROOT);
            data.set("cooldowns." + target.getUniqueId() + "." + kit, null);
            data.set("claimed." + target.getUniqueId() + "." + kit, null);
            saveData();
            say(sender, "&aReset " + kit + " for " + args[1] + ".");
            return true;
        }

        // create / edit / delete need a kit name
        if (args.length < 2) {
            say(sender, "&cUsage: /kit " + sub + " <name>");
            return true;
        }
        String kit = args[1].toLowerCase(Locale.ROOT);

        if (sub.equals("create")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Run this in-game so the editor can open.");
                return true;
            }
            if (!kit.matches("[a-z0-9_-]+")) {
                say(sender, "&cKit names can only use letters, numbers, - and _.");
                return true;
            }
            if (SUBCOMMANDS.contains(kit)) {
                say(sender, "&c'" + kit + "' is reserved. Pick another name.");
                return true;
            }
            if (kitExists(kit)) {
                say(sender, "&cThat kit already exists. Use /kit edit " + kit);
                return true;
            }
            if (Bukkit.getCommandMap().getCommand(kit) != null) {
                say(sender, "&cA command called /" + kit + " already exists on this server. Pick another name.");
                return true;
            }
            createKit(kit);
            syncKitCommands();
            say(sender, "&aCreated kit &b" + kit + "&a. Players can now use &f/" + kit + "&a. Add items below, then close the menu to save.");
            gui.openEditor(player, kit);
            return true;
        }

        if (!kitExists(kit)) {
            msg(sender, "unknown-kit");
            return true;
        }

        if (sub.equals("delete")) {
            deleteKit(kit);
            syncKitCommands();
            say(sender, "&aDeleted kit " + kit + " and its /" + kit + " command.");
            return true;
        }

        // edit
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Run this in-game so the editor can open.");
            return true;
        }
        gui.openEditor(player, kit);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = sender.hasPermission("havenkits.admin");
        if (args.length == 1) {
            List<String> opts = kitNames().stream().filter(k -> hasKitAccess(sender, k)).collect(Collectors.toList());
            opts.add("list");
            if (admin) opts.addAll(SUBCOMMANDS);
            String typed = args[0].toLowerCase(Locale.ROOT);
            return opts.stream().distinct().filter(o -> o.startsWith(typed)).collect(Collectors.toList());
        }
        if (admin && args.length == 2 && (args[0].equalsIgnoreCase("edit") || args[0].equalsIgnoreCase("delete"))) {
            return kitNames().stream().filter(k -> k.startsWith(args[1].toLowerCase(Locale.ROOT))).collect(Collectors.toList());
        }
        if (admin && args.length == 3 && args[0].equalsIgnoreCase("reset")) {
            return kitNames().stream().filter(k -> k.startsWith(args[2].toLowerCase(Locale.ROOT))).collect(Collectors.toList());
        }
        return new ArrayList<>();
    }
}
