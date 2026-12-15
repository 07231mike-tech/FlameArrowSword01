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
import java.io.InputStream;
import java.net.URI;
import java.security.MessageDigest;
import java.util.*;

public class FlameArrowPlugin extends JavaPlugin implements Listener {
    private static final String TAG = "flame_sword_arrow";
    private NamespacedKey key;
    private final Map<UUID, Location> pinned = new HashMap<>();
    private final Map<UUID, UUID> arrowTarget = new HashMap<>();
    private final Map<UUID, Long> cd = new HashMap<>();
    private double dmg, range, height, speed;
    private int cdSec;
    private boolean forcePack;
    private String packUrl;
    private byte[] packHash;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadCfg();
        key = new NamespacedKey(this, "exclusive_flame_sword");
        getServer().getPluginManager().registerEvents(this, this);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, e -> {
            e.registrar().register(Commands.literal("givesword").requires(s -> s.getSender().hasPermission("flamearrow.give"))
                .executes(c -> {
                    if (c.getSource().getSender() instanceof Player p) {
                        p.getInventory().addItem(makeSword());
                        p.sendMessage(Component.text("已獲得專屬武器：烈焰審判之劍！", NamedTextColor.GOLD));
                    }
                    return 1;
                }).build());
            e.registrar().register(Commands.literal("swordreload").requires(s -> s.getSender().hasPermission("flamearrow.reload"))
                .executes(c -> {
                    reloadConfig(); loadCfg();
                    c.getSource().getSender().sendMessage(Component.text("FlameArrowSword 設定檔與材質包驗證碼已更新！", NamedTextColor.GREEN));
                    return 1;
                }).build());
        });

        new BukkitRunnable() {
            double ang = 0;
            @Override
            public void run() {
                if (pinned.isEmpty()) return;
                ang += 0.25;
                var it = pinned.entrySet().iterator();
                while (it.hasNext()) {
                    var en = it.next();
                    Entity ent = Bukkit.getEntity(en.getKey());
                    if (ent == null || !ent.isValid() || ent.isDead()) { it.remove(); continue; }
                    Location loc = en.getValue().clone(), cur = ent.getLocation();
                    loc.setYaw(cur.getYaw()); loc.setPitch(cur.getPitch());
                    ent.setVelocity(new Vector(0, 0, 0));
                    if (cur.distanceSquared(loc) > 0.0001) ent.teleport(loc);
                    for (int i = 0; i < 16; i++) {
                        double t = (2 * Math.PI * i / 16) + ang;
                        loc.getWorld().spawnParticle((i % 2 == 0) ? Particle.FLAME : Particle.SOUL_FIRE_FLAME,
                            loc.clone().add(Math.cos(t) * 1.1, 0.15, Math.sin(t) * 1.1), 1, 0.02, 0.02, 0.02, 0.0);
                    }
                }
            }
        }.runTaskTimer(this, 0L, 1L);
    }

    private void loadCfg() {
        dmg = getConfig().getDouble("damage", 1000.0);
        cdSec = getConfig().getInt("cooldown-seconds", 10);
        range = getConfig().getDouble("skill-range", 30.0);
        height = getConfig().getDouble("spawn-height", 8.0);
        speed = Math.max(0.05, getConfig().getDouble("fall-speed", 0.35));
        forcePack = getConfig().getBoolean("force-resource-pack", true);
        String user = getConfig().getString("github-user", "07231mike-tech");
        String repo = getConfig().getString("github-repo", "FlameArrowSword01");
        packUrl = "https://" + "github.com/" + user + "/" + repo + "/releases/download/latest/FlameArrowPack.zip";
        packHash = null;
        Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
            try (InputStream in = URI.create(packUrl).toURL().openStream()) {
                MessageDigest md = MessageDigest.getInstance("SHA-1");
                byte[] buf = new byte[8192]; int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
                packHash = md.digest();
                getLogger().info("已成功從 GitHub 載入專屬材質包驗證碼！");
            } catch (Exception ex) {
                getLogger().warning("暫時無法讀取遠端材質包驗證碼，將直接推送網址：" + ex.getMessage());
            }
        });
    }
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (forcePack && packUrl != null) {
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (e.getPlayer().isOnline()) {
                    e.getPlayer().setResourcePack(packUrl, packHash,
                        Component.text("本伺服器需要安裝「烈焰審判之劍」專屬材質包才能遊玩！", NamedTextColor.GOLD), true);
                }
            }, 10L);
        }
    }

    private ItemStack makeSword() {
        ItemStack s = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta m = s.getItemMeta();
        if (m != null) {
            m.displayName(Component.text("烈焰審判之劍", NamedTextColor.GOLD, TextDecoration.BOLD).decoration(TextDecoration.ITALIC, false));
            m.lore(List.of(
                Component.text("右鍵鎖定（" + (int) range + " 格）：火焰鎖鏈禁錮並封鎖珍珠/風彈", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false),
                Component.text("高空降下無視盾牌爆裂烈焰箭（傷害 " + (int) dmg + "）", NamedTextColor.RED).decoration(TextDecoration.ITALIC, false),
                Component.text("冷卻 " + cdSec + " 秒（冷卻期間可正常左鍵揮砍）", NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false)
            ));
            m.setUnbreakable(true);
            m.setItemModel(new NamespacedKey(this, "judgement_sword"));
            m.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
            s.setItemMeta(m);
        }
        return s;
    }

    private boolean isSword(ItemStack i) { return i != null && i.hasItemMeta() && i.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE); }

    private boolean onCd(Player p) {
        Long exp = cd.get(p.getUniqueId());
        if (exp != null && exp > System.currentTimeMillis()) {
            p.sendActionBar(Component.text(String.format("冷卻中：剩餘 %.1f 秒", (exp - System.currentTimeMillis()) / 1000.0), NamedTextColor.YELLOW));
            return true;
        }
        return false;
    }

    private void unpin(UUID id) {
        if (id != null && pinned.remove(id) != null) {
            Entity e = Bukkit.getEntity(id);
            if (e instanceof LivingEntity le) { le.removePotionEffect(PotionEffectType.SLOWNESS); le.removePotionEffect(PotionEffectType.JUMP_BOOST); }
            if (e instanceof Mob m) m.setAware(true);
            if (e instanceof Player p && p.isOnline()) p.sendActionBar(Component.text("定身已解除！", NamedTextColor.GREEN));
        }
    }

    private void cast(Player p, ItemStack w, LivingEntity t) {
        cd.put(p.getUniqueId(), System.currentTimeMillis() + (cdSec * 1000L));
        p.setCooldown(w.getType(), cdSec * 20);
        pinned.put(t.getUniqueId(), t.getLocation().clone());
        t.setVelocity(new Vector(0, 0, 0));
        t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 10, false, false));
        t.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 100, 200, false, false));
        t.getWorld().playSound(t.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.9f);
        if (t instanceof Mob m) { m.setTarget(null); m.setAware(false); }
        if (t instanceof Player tp) tp.sendActionBar(Component.text("你被火焰鎖鏈禁錮，無法移動或使用珍珠/風彈！", NamedTextColor.RED));

        Arrow a = t.getWorld().spawn(t.getLocation().add(0, t.getHeight() + height, 0), Arrow.class, ar -> {
            ar.setShooter(p); ar.setGravity(false); ar.setPierceLevel(1); ar.setDamage(dmg / speed);
            ar.setFireTicks(200); ar.setVisibleByDefault(false); ar.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            ar.setVelocity(new Vector(0, -speed, 0)); ar.addScoreboardTag(TAG);
        });

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!a.isValid() || a.isDead() || a.isOnGround()) { cancel(); return; }
                a.getWorld().spawnParticle(Particle.FLAME, a.getLocation(), 8, 0.08, 0.08, 0.08, 0.01);
            }
        }.runTaskTimer(this, 0L, 1L);

        UUID tid = t.getUniqueId(), aid = a.getUniqueId();
        arrowTarget.put(aid, tid);
        Bukkit.getScheduler().runTaskLater(this, () -> { if (arrowTarget.remove(aid) != null) { unpin(tid); if (a.isValid()) a.remove(); } }, 120L);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent e) {
        Player p = e.getPlayer(); ItemStack it = e.getItem();
        if (pinned.containsKey(p.getUniqueId()) && it != null && (it.getType() == Material.ENDER_PEARL || it.getType() == Material.WIND_CHARGE)) {
            e.setCancelled(true); p.sendActionBar(Component.text("禁錮期間無法使用珍珠或風彈！", NamedTextColor.RED)); return;
        }
        if (e.getHand() != EquipmentSlot.HAND || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) || !isSword(it) || onCd(p)) return;
        RayTraceResult r = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(), range, 0.8, ent -> ent instanceof LivingEntity && !ent.getUniqueId().equals(p.getUniqueId()));
        if (r != null && r.getHitEntity() instanceof LivingEntity t) cast(p, it, t);
        else p.sendActionBar(Component.text("前方 " + (int) range + " 格內沒有鎖定到目標！", NamedTextColor.GRAY));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (e.getEntity().getShooter() instanceof Player p && pinned.containsKey(p.getUniqueId()) && (e.getEntityType() == EntityType.ENDER_PEARL || e.getEntityType() == EntityType.WIND_CHARGE)) {
            e.setCancelled(true); p.sendActionBar(Component.text("禁錮期間無法使用珍珠或風彈！", NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClickEnt(PlayerInteractEntityEvent e) {
        if (e.getHand() == EquipmentSlot.HAND && e.getRightClicked() instanceof LivingEntity t) {
            ItemStack w = e.getPlayer().getInventory().getItemInMainHand();
            if (isSword(w) && !onCd(e.getPlayer())) cast(e.getPlayer(), w, t);
        }
    }

    @EventHandler
    public void onHit(ProjectileHitEvent e) {
        if (e.getEntity() instanceof Arrow a && a.getScoreboardTags().contains(TAG)) {
            Location l = (e.getHitEntity() != null) ? e.getHitEntity().getLocation().add(0, 1.0, 0) : a.getLocation();
            World w = l.getWorld();
            w.spawnParticle(Particle.FLAME, l, 60, 0.5, 0.5, 0.5, 0.25);
            w.spawnParticle(Particle.SOUL_FIRE_FLAME, l, 30, 0.4, 0.4, 0.4, 0.2);
            w.spawnParticle(Particle.LAVA, l, 25, 0.4, 0.4, 0.4, 0.0);
            w.playSound(l, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.2f);
            if (e.getHitEntity() instanceof Player tp && tp.isBlocking()) { tp.setFireTicks(200); tp.damage(dmg, (a.getShooter() instanceof Entity sh) ? sh : a); }
            unpin(arrowTarget.remove(a.getUniqueId()));
            a.remove();
        }
    }

    @EventHandler public void onDeath(EntityDeathEvent e) { unpin(e.getEntity().getUniqueId()); }
    @EventHandler public void onQuit(PlayerQuitEvent e) { unpin(e.getPlayer().getUniqueId()); cd.remove(e.getPlayer().getUniqueId()); }
}

