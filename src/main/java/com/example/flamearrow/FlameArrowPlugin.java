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
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class FlameArrowPlugin extends JavaPlugin implements Listener {

    private static final String ARROW_TAG = "flame_sword_hidden_arrow";
    private NamespacedKey swordKey;

    // 紀錄目前被釘在原地的實體 UUID
    private final Set<UUID> pinnedEntities = new HashSet<>();
    // 紀錄「箭矢 UUID -> 被釘住的目標 UUID」的對應關係
    private final Map<UUID, UUID> arrowToTarget = new HashMap<>();

    @Override
    public void onEnable() {
        this.swordKey = new NamespacedKey(this, "exclusive_flame_sword");
        getServer().getPluginManager().registerEvents(this, this);

        // 註冊指令 /givesword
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

        getLogger().info("FlameArrowSword 定身落箭版已成功載入！");
    }

    private ItemStack createExclusiveSword() {
        ItemStack sword = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = sword.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("烈焰審判之劍", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .decoration(TextDecoration.ITALIC, false));
            meta.lore(java.util.List.of(
                    Component.text("擊中敵人時將其釘在原地", NamedTextColor.GRAY)
                            .decoration(TextDecoration.ITALIC, false),
                    Component.text("並從 3 格高空降下隱形烈焰箭矢", NamedTextColor.RED)
                            .decoration(TextDecoration.ITALIC, false)
            ));
            meta.getPersistentDataContainer().set(swordKey, PersistentDataType.BYTE, (byte) 1);
            sword.setItemMeta(meta);
        }
        return sword;
    }

    private boolean isExclusiveSword(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(swordKey, PersistentDataType.BYTE);
    }

    // 釘住目標的輔助方法
    private void pinTarget(LivingEntity target) {
        pinnedEntities.add(target.getUniqueId());
        target.setVelocity(new Vector(0, 0, 0));
        if (target instanceof Mob mob) {
            mob.setAware(false); // 暫停怪物移動與 AI
        }
        if (target instanceof Player player) {
            player.sendActionBar(Component.text("你被烈焰審判之劍釘在原地了！", NamedTextColor.RED));
        }
    }

    // 解除定身的輔助方法
    private void unpinTarget(UUID targetId) {
        if (targetId == null) return;
        if (pinnedEntities.remove(targetId)) {
            Entity entity = Bukkit.getEntity(targetId);
            if (entity instanceof Mob mob) {
                mob.setAware(true); // 恢復怪物行動
            }
            if (entity instanceof Player player && player.isOnline()) {
                player.sendActionBar(Component.text("定身已解除！", NamedTextColor.GREEN));
            }
        }
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onSwordHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;

        ItemStack weapon = attacker.getInventory().getItemInMainHand();
        if (!isExclusiveSword(weapon)) return;

        // 1. 立即將目標釘在原地（延遲 1 tick 歸零擊退向量，確保不會被劍砍飛）
        pinTarget(target);
        Bukkit.getScheduler().runTask(this, () -> {
            if (pinnedEntities.contains(target.getUniqueId())) {
                target.setVelocity(new Vector(0, 0, 0));
            }
        });

        // 2. 在目標頭頂上方 3.0 格生成隱形燃燒箭矢
        Location spawnLoc = target.getLocation().add(0, target.getHeight() + 3.0, 0);

        Arrow arrow = target.getWorld().spawn(spawnLoc, Arrow.class, a -> {
            a.setShooter(attacker);
            a.setDamage(50.0);
            a.setFireTicks(200);
            a.setVisibleByDefault(false);
            a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            a.setVelocity(new Vector(0, -0.75, 0)); // 從 3 格高處垂直落下（約 0.25 秒命中）
            a.addScoreboardTag(ARROW_TAG);
        });

        // 綁定箭矢與目標，確保箭矢命中時解除該目標定身
        UUID targetId = target.getUniqueId();
        UUID arrowId = arrow.getUniqueId();
        arrowToTarget.put(arrowId, targetId);

        // 安全機制：最多 3 秒（60 ticks）後強制解除定身並清理箭矢，避免上方有方塊擋住箭矢導致永久卡死
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (arrowToTarget.remove(arrowId) != null) {
                unpinTarget(targetId);
                if (arrow.isValid()) {
                    arrow.remove();
                }
            }
        }, 60L);
    }

    // 箭矢擊中目標或方塊時，立刻解除定身並移除箭矢
    @EventHandler
    public void onArrowHit(ProjectileHitEvent event) {
        if (event.getEntity() instanceof Arrow arrow && arrow.getScoreboardTags().contains(ARROW_TAG)) {
            UUID targetId = arrowToTarget.remove(arrow.getUniqueId());
            unpinTarget(targetId);
            arrow.remove();
        }
    }

    // 禁止被釘住的玩家移動位置（允許轉動視角）
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (pinnedEntities.contains(event.getPlayer().getUniqueId())) {
            Location from = event.getFrom();
            Location to = event.getTo();
            if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
                Location locked = from.clone();
                locked.setYaw(to.getYaw());
                locked.setPitch(to.getPitch());
                event.setTo(locked);
            }
        }
    }

    // 目標死亡或離線時自動清理定身狀態
    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        unpinTarget(event.getEntity().getUniqueId());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        unpinTarget(event.getPlayer().getUniqueId());
    }
}
