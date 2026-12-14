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
    private static final double SKILL_RANGE = 15.0;

    private NamespacedKey swordKey;
    private final Set<UUID> pinned = new HashSet<>();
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
    }

    private ItemStack createSword() {
        ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = sword.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("烈焰審判之劍", NamedTextColor.GOLD, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                Component.text("右鍵鎖定目標：將其釘在原地並發出鐵砧巨響", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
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

    private boolean checkCooldown(Player player) {
        Long expire = cooldowns.get(player.getUniqueId());
        if (expire != null && expire > System.currentTimeMillis()) {
            double sec = (expire - System.currentTimeMillis()) / 1000.0;
            player.sendActionBar(Component.text(String.format("烈焰審判冷卻中：剩餘 %.1f 秒", sec), NamedTextColor.YELLOW));
            return true;
        }
        return false;
    }

    private void unpin(UUID id) {
        if (id != null && pinned.remove(id)) {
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

        pinned.add(target.getUniqueId());
        target.setVelocity(new Vector(0, 0, 0));
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 254, false, false));
        target.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 100, 250, false, false));
        target.getWorld().playSound(target.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.9f);
        if (target instanceof Mob mob) mob.setAware(false);
        if (target instanceof Player p) p.sendActionBar(Component.text("你被烈焰審判之劍釘在原地了！", NamedTextColor.RED));
        Bukkit.getScheduler().runTask(this, () -> { if (pinned.contains(target.getUniqueId())) target.setVelocity(new Vector(0, 0, 0)); });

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
        if (!isSword(weapon)) return;

        Player player = e.getPlayer();
        if (checkCooldown(player)) return;

        RayTraceResult res = player.getWorld().rayTraceEntities(
            player.getEyeLocation(),
            player.getEyeLocation().getDirection(),
            SKILL_RANGE,
            0.8,
            ent -> ent instanceof LivingEntity && !ent.getUniqueId().equals(player.getUniqueId())
        );

        if (res != null && res.getHitEntity() instanceof LivingEntity target) {
            castSkill(player, weapon, target);
        } else {
            player.sendActionBar(Component.text("前方 15 格內沒有鎖定到目標！", NamedTextColor.GRAY));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onRightClickEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player player = e.getPlayer();
        ItemStack weapon = player.getInventory().getItemInMainHand();
        if (!isSword(weapon) || !(e.getRightClicked() instanceof LivingEntity target)) return;

        if (checkCooldown(player)) return;
        castSkill(player, weapon, target);
    }

    @EventHandler
    public void onArrowHit(ProjectileHitEvent e) {
        if (e.getEntity() instanceof Arrow a && a.getScoreboardTags().contains(ARROW_TAG)) {
            unpin(arrowToTarget.remove(a.getUniqueId()));
            a.remove();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (pinned.contains(e.getPlayer().getUniqueId())) {
            Location f = e.getFrom(), t = e.getTo();
            if (f.getX() != t.getX() || f.getY() != t.getY() || f.getZ() != t.getZ()) {
                Location l = f.clone(); l.setYaw(t.getYaw()); l.setPitch(t.getPitch()); e.setTo(l);
            }
        }
    }

    @EventHandler public void onDeath(EntityDeathEvent e) { unpin(e.getEntity().getUniqueId()); }
    @EventHandler public void onQuit(PlayerQuitEvent e) { unpin(e.getPlayer().getUniqueId()); cooldowns.remove(e.getPlayer().getUniqueId()); }
}
