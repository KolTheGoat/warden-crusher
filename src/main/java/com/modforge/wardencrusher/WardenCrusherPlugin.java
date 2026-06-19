package com.modforge.wardencrusher;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public final class WardenCrusherPlugin extends JavaPlugin implements Listener, CommandExecutor {
    private static final long CRUSH_COOLDOWN_MS = 8_000;
    private static final long IMPACT_WINDOW_MS = 3_500;
    private static final double CRUSH_RADIUS = 6.0;
    private static final double CRUSH_DAMAGE = 13.0;

    private NamespacedKey crusherKey;
    private NamespacedKey recipeKey;
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Map<UUID, Long> impactReadyUntil = new HashMap<>();

    @Override
    public void onEnable() {
        crusherKey = new NamespacedKey(this, "warden_crusher");
        recipeKey = new NamespacedKey(this, "warden_crusher_recipe");

        Bukkit.getPluginManager().registerEvents(this, this);
        registerRecipe();

        if (getCommand("wardencrusher") != null) {
            getCommand("wardencrusher").setExecutor(this);
        }
    }

    @Override
    public void onDisable() {
        cooldowns.clear();
        impactReadyUntil.clear();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can receive a Warden Crusher.");
            return true;
        }

        player.getInventory().addItem(createCrusher());
        player.sendMessage(ChatColor.DARK_AQUA + "Warden Crusher added to your inventory.");
        return true;
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }

        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Player player = event.getPlayer();
        if (!isCrusher(player.getInventory().getItemInMainHand())) {
            return;
        }

        event.setCancelled(true);
        long now = System.currentTimeMillis();
        long lastCrush = cooldowns.getOrDefault(player.getUniqueId(), 0L);
        long remaining = CRUSH_COOLDOWN_MS - (now - lastCrush);

        if (remaining > 0) {
            player.sendActionBar(ChatColor.RED + "Sonic core recharging: " + String.format("%.1f", remaining / 1000.0) + "s");
            return;
        }

        cooldowns.put(player.getUniqueId(), now);
        impactReadyUntil.put(player.getUniqueId(), now + IMPACT_WINDOW_MS);

        Vector direction = player.getLocation().getDirection().normalize();
        player.setVelocity(direction.multiply(1.05).setY(1.25));
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_WARDEN_SONIC_CHARGE, 1.0f, 0.9f);
        player.getWorld().spawnParticle(Particle.SCULK_SOUL, player.getLocation().add(0, 0.7, 0), 36, 0.35, 0.4, 0.35, 0.04);
        player.sendActionBar(ChatColor.DARK_AQUA + "Warden impact primed. Land to crush.");
    }

    @EventHandler
    public void onFallDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }

        if (event.getCause() != EntityDamageEvent.DamageCause.FALL) {
            return;
        }

        Long readyUntil = impactReadyUntil.remove(player.getUniqueId());
        if (readyUntil == null || readyUntil < System.currentTimeMillis()) {
            return;
        }

        event.setCancelled(true);
        crush(player);
    }

    private void crush(Player player) {
        Location center = player.getLocation();
        player.getWorld().playSound(center, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.0f, 0.65f);
        player.getWorld().playSound(center, Sound.BLOCK_SCULK_SHRIEKER_SHRIEK, 0.75f, 0.7f);
        player.getWorld().spawnParticle(Particle.SONIC_BOOM, center.add(0, 1.0, 0), 1, 0, 0, 0, 0);
        player.getWorld().spawnParticle(Particle.SCULK_SOUL, player.getLocation().add(0, 0.2, 0), 120, 2.7, 0.2, 2.7, 0.08);
        player.getWorld().spawnParticle(Particle.CRIT, player.getLocation().add(0, 0.25, 0), 95, 2.5, 0.25, 2.5, 0.22);

        for (Entity nearby : player.getNearbyEntities(CRUSH_RADIUS, CRUSH_RADIUS, CRUSH_RADIUS)) {
            if (!(nearby instanceof LivingEntity target) || target.equals(player)) {
                continue;
            }

            double distance = Math.max(1.0, target.getLocation().distance(player.getLocation()));
            double damage = Math.max(5.0, CRUSH_DAMAGE - distance);
            target.damage(damage, player);

            Vector knockback = target.getLocation().toVector().subtract(player.getLocation().toVector()).normalize();
            knockback.multiply(1.85).setY(0.7);
            target.setVelocity(knockback);
        }

        player.sendActionBar(ChatColor.DARK_AQUA + "Warden Crusher impact!");
    }

    private void registerRecipe() {
        ShapedRecipe recipe = new ShapedRecipe(recipeKey, createCrusher());
        recipe.shape("ESE", " N ", " B ");
        recipe.setIngredient('E', Material.ECHO_SHARD);
        recipe.setIngredient('S', Material.SCULK_CATALYST);
        recipe.setIngredient('N', Material.NETHERITE_INGOT);
        recipe.setIngredient('B', Material.BREEZE_ROD);
        Bukkit.addRecipe(recipe);
    }

    private ItemStack createCrusher() {
        ItemStack item = new ItemStack(Material.MACE);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(ChatColor.DARK_AQUA + "" + ChatColor.BOLD + "Warden Crusher");
        meta.setLore(java.util.List.of(
                ChatColor.GRAY + "Right-click to leap with a sonic charge.",
                ChatColor.GRAY + "Land after charging to crush enemies with a sculk shockwave.",
                ChatColor.DARK_GRAY + "Craftable ModForge weapon"));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(crusherKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    private boolean isCrusher(ItemStack item) {
        if (item == null || item.getType() != Material.MACE || !item.hasItemMeta()) {
            return false;
        }

        Byte marker = item.getItemMeta().getPersistentDataContainer().get(crusherKey, PersistentDataType.BYTE);
        return marker != null && marker == (byte) 1;
    }
}
