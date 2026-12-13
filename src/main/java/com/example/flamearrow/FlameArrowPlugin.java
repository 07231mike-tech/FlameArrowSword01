package com.example.flamearrow;

import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class FlameArrowPlugin extends JavaPlugin implements Listener {

    private static final String ARROW_TAG = "flame_sword_hidden_arrow";
    private static final long COOLDOWN_MS = 10_000L; // 10 秒冷卻（毫秒）
    private static final int COOLDOWN_TICKS = 200;    // 10 秒冷卻（200 ticks）

    private NamespacedKey swordKey;

    private final Set<UUID> pinnedEntities = new HashSet<>();
    private final Map<UUID, UUID> arrowToTarget = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    @Override
    public void onEnable() {
        this.swordKey = new NamespacedKey(this, "exclusive_flame_sword");
        getServer().getPluginManager().registerEvents(this, this);

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(
                Commands.literal("givesword")
                    .requires(source -> source.getSender().hasPermission("flamearrow.give"))
                    .executes(ctx -> {
                        if (ctx.getSource().getSender() instanceof Player player) {
                            player.getInventory().addItem(createExclusiveSword());
                            player.sendMessage(Component.text("已獲得專屬武器：烈焰審判之劍！", NamedTextColor.GOLD));
                        } else {
                            ctx.getSource().getSender().sendMessage("此指令僅限玩家在遊戲內執行！");
                        }
                        return 1;
                    })
                    .build(),
                "取得專屬烈焰審判之劍"
            );
        });

        getLogger().info("FlameArrowSword 高空落箭耐久無限版已成功載入！");
    }

    private ItemStack createExclusiveSword() {
        ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = sword.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("烈焰審判之劍", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text("擊中敵人時將其釘在原地並發出鐵砧巨響", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("從 8 格高空降下烈焰軌跡箭矢（傷害 50）", NamedTextColor.RED)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("冷卻時間：10 秒（冷卻期間無法揮擊）", NamedTextColor.YELLOW)
                            .decoration(TextDecoration.ITALIC, false)
            ));
            meta.setUnbreakable(true); // 設定耐久無限
            meta.getPersistentDataContainer().set(swordKey, PersistentDataType.BYTE, (byte) 1);
            sword.setItemMeta(meta);
        }
        return sword;
    }

    private boolean isExclusiveSword(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(swordKey, PersistentDataType.BYTE);
    }

    // 檢查玩家是否仍在冷卻中，若是則提示剩餘時間並回傳 true
    private boolean checkAndNotifyCooldown(Player player) {
        Long expireTime = cooldowns.get(player.getUniqueId());
        if (expireTime != null) {
            long now = System.currentTimeMillis();
            if (now  {
            if (pinnedEntities.contains(target.getUniqueId())) {
                target.setVelocity(new Vector(0, 0, 0));
            }
        });

        // 2. 在目標頭頂上方 8.0 格生成隱形燃燒箭矢
        Location spawnLoc = target.getLocation().add(0, target.getHeight() + 8.0, 0);

        Arrow arrow = target.getWorld().spawn(spawnLoc, Arrow.class, a -> {
            a.setShooter(attacker);
            a.setDamage(50.0);
            a.setFireTicks(200);
            a.setVisibleByDefault(false);
            a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            a.setVelocity(new Vector(0, -1.1, 0)); // 從 8 格高空高速垂直落下
            a.addScoreboardTag(ARROW_TAG);
        });

        // 3. 每 tick 在箭矢飛行路徑上生成火焰粒子軌跡
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!arrow.isValid() || arrow.isDead() || arrow.isOnGround()) {
                    cancel();
                    return;
                }
                arrow.getWorld().spawnParticle(
                        Particle.FLAME,
                        arrow.getLocation(),
                        8,
                        0.08,
                        0.08,
                        0.08,
                        0.01
                );
            }
        }.runTaskTimer(this, 0L, 1L);

        UUID targetId = target.getUniqueId();
        UUID arrowId = arrow.getUniqueId();
        arrowToTarget.put(arrowId, targetId);

        // 安全機制：最多 4 秒（80 ticks）後強制解除定身並清理箭矢
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (arrowToTarget.remove(arrowId) != null) {
                unpinTarget(targetId);
                if (arrow.isValid()) {
                    arrow.remove();
                }
            }
        }, 80L);
    }

    @EventHandler
    public void onArrowHit(ProjectileHitEvent event) {
        if (event.getEntity() instanceof Arrow arrow && arrow.getScoreboardTags().contains(ARROW_TAG)) {
            UUID targetId = arrowToTarget.remove(arrow.getUniqueId());
            unpinTarget(targetId);
            arrow.remove();
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (pinnedEntities.contains(event.getPlayer().getUniqueId())) {
            Location from = event.getFrom();
            Location to = event.getTo();
            if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
                Location locked = from.clone();
