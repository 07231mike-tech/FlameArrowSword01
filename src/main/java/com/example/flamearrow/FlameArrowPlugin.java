package com.example.flamearrow;

import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import java.util.*;

public class FlameArrowPlugin extends JavaPlugin implements Listener {
    private static final String ARROW_TAG = "flame_sword_hidden_arrow";
    private static final long COOLDOWN_MS = 10_000L;
    private static final int COOLDOWN_TICKS = 200;
    private NamespacedKey swordKey;
    private final Map<UUID, Location> pinned = new HashMap<>();
    private final Map<UUID, UUID> arrowToTarget = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    @Override
    public void onEnable() {
        this.swordKey = new NamespacedKey(this, "exclusive_flame_sword");
        getServer().getPluginManager().registerEvents(this, this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, e -> e.registrar().register(
            Commands.literal("givesword")
                .requires(s -> s.getSender().hasPermission("flamearrow.give"))
                .executes(ctx -> {
                    if (ctx.getSource().getSender() instanceof Player p) {
                        p.getInventory().addItem(createSword());
                        p.sendMessage(Component.text("已獲得專屬武器：烈焰審判之劍！", NamedTextColor.GOLD));
                    }
                    return 1;
                }).build(), "取得專屬烈焰審判之劍"
        ));

        new BukkitRunnable() {
            double angle = 0;
            @Override
            public void run() {
                if (pinned.isEmpty()) return;
                angle += 0.25;
                Iterator<Map.Entry<UUID, Location>> it = pinned.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<UUID, Location> entry = it.next();
                    Entity ent = Bukkit.getEntity(entry.getKey());
                    if (ent == null || !ent.isValid() || ent.isDead()) { it.remove(); continue; }
                    Location anchor = entry.getValue().clone(), cur = ent.getLocation();
                    anchor.setYaw(cur.getYaw()); anchor.setPitch(cur.getPitch());
                    ent.setVelocity(new Vector(0, 0, 0));
                    if (cur.distanceSquared(anchor) > 0.0001) ent.teleport(anchor);

                    World w = anchor.getWorld();
                    for (int i = 0; i < 16; i++) {
                        double theta = (2 * Math.PI * i / 16) + angle;
                        Location pLoc = anchor.clone().add(Math.cos(theta) * 1.1, 0.15, Math.sin(theta) * 1.1);
                        w.spawnParticle((i % 2 == 0) ? Particle.FLAME : Particle.SOUL_FIRE_FLAME, pLoc, 1, 0.02, 0.02, 0.02, 0.0);
                    }
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private ItemStack createSword() {
        ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = sword.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("烈焰審判之劍", NamedTextColor.GOLD, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                Component.text("右鍵鎖定目標：腳下展開火焰鎖鏈並發出鐵砧巨響", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("從 8 格高空緩緩降下烈焰軌跡箭矢（傷害 50）", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false),
                Component.text("冷卻時間：10 秒（冷卻期間可正常左鍵揮砍）", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
            ));
            meta.setUnbreakable(true);
            meta.getPersistentDataContainer().set(swordKey, PersistentDataType.BYTE, (byte) 1);
            sword.setItemMeta(meta);
        }
        return sword;
    }

    private boolean isSword(ItemStack item) {
        return item != null && item.hasItemMeta() && item.getItemMeta().getPersistentDataContainer().has(swordKey, PersistentDataType.BYTE);
    }

    private boolean checkCooldown(Player p) {
        Long exp = cooldowns.get(p.getUniqueId());
        if (exp != null && exp > System.currentTimeMillis()) {
            p.sendActionBar(Component.text(String.format("烈焰審判冷卻中：剩餘 %.1f 秒", (exp - System.currentTimeMillis()) / 1000.0), NamedTextColor.YELLOW));
            return true;
        }
        return false;
    }

    private void unpin(UUID id) {
        if (id != null && pinned.remove(id) != null) {
            Entity e = Bukkit.getEntity(id);
            if (e instanceof LivingEntity le) {
                le.removePotionEffect(PotionEffectType.SLOWNESS);
                le.removePotionEffect(PotionEffectType.JUMP_BOOST);
            }
            if (e instanceof Mob mob) mob.setAware(true);
            if (e instanceof Player p && p.isOnline()) p.sendActionBar(Component.text("定身已解除！", NamedTextColor.GREEN));
        }
    }

    private void castSkill(Player caster, ItemStack weapon, LivingEntity target) {
        cooldowns.put(caster.getUniqueId(), System.currentTimeMillis() + COOLDOWN_MS);
        caster.setCooldown(weapon.getType(), COOLDOWN_TICKS);

        pinned.put(target.getUniqueId(), target.getLocation().clone());
        target.setVelocity(new Vector(0, 0, 0));
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 10, false, false));
        target.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 100, 200, false, false));
        target.getWorld().playSound(target.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.9f);
        if (target instanceof Mob mob) { mob.setTarget(null); mob.setAware(false); }
        if (target instanceof Player p) p.sendActionBar(Component.text("你被烈焰審判之劍的火焰鎖鏈禁錮了！", NamedTextColor.RED));

        Location loc = target.getLocation().add(0, target.getHeight() + 8.0, 0);
        Arrow arrow = target.getWorld().spawn(loc, Arrow.class, a -> {
            a.setShooter(caster);
            a.setGravity(false);
            a.setDamage(142.8);
            a.setFireTicks(200);
            a.setVisibleByDefault(false);
            a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            a.setVelocity(new Vector(0, -0.35, 0));
            a.addScoreboardTag(ARROW_TAG);
        });

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!arrow.isValid() || arrow.isDead() || arrow.isOnGround()) { cancel(); return; }
                arrow.getWorld().spawnParticle(Particle.FLAME, arrow.getLocation(), 8, 0.08, 0.08, 0.08, 0.01);
            }
        }.runTaskTimer(this, 0L, 1L);

        UUID tid = target.getUniqueId(), aid = arrow.getUniqueId();
        arrowToTarget.put(aid, tid);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (arrowToTarget.remove(aid) != null) { unpin(tid); if (arrow.isValid()) arrow.remove(); }
        }, 100L);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRightClick(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack weapon = e.getItem();
        if (!isSword(weapon) || checkCooldown(e.getPlayer())) return;

        Player p = e.getPlayer();
        RayTraceResult res = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(), 15.0, 0.8, ent -> ent instanceof LivingEntity && !ent.getUniqueId().equals(p.getUniqueId()));
        if (res != null && res.getHitEntity() instanceof LivingEntity target) castSkill(p, weapon, target);
        else p.sendActionBar(Component.text("前方 15 格內沒有鎖定到目標！", NamedTextColor.GRAY));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRightClickEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack weapon = p.getInventory().getItemInMainHand();
        if (isSword(weapon) && e.getRightClicked() instanceof LivingEntity target && !checkCooldown(p)) {
            castSkill(p, weapon, target);
        }
    }

    @EventHandler
    public void onArrowHit(ProjectileHitEvent e) {
        if (e.getEntity() instanceof Arrow a && a.getScoreboardTags().contains(ARROW_TAG)) {
            unpin(arrowToTarget.remove(a.getUniqueId()));
            a.remove();
        }
    }

    @EventHandler public void onDeath(EntityDeathEvent e) { unpin(e.getEntity().getUniqueId()); }
    @EventHandler public void onQuit(PlayerQuitEvent e) { unpin(e.getPlayer().getUniqueId()); cooldowns.remove(e.getPlayer().getUniqueId()); }
}
