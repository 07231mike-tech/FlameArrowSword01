package com.example.flamearrow;

import org.bukkit.Location;
import org.bukkit.Tag;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

public class FlameArrowPlugin extends JavaPlugin implements Listener {

    private static final String ARROW_TAG = "flame_sword_hidden_arrow";

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("FlameArrowSword 已成功載入！");
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onSwordHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;

        ItemStack weapon = attacker.getInventory().getItemInMainHand();
        if (!Tag.ITEMS_SWORDS.isTagged(weapon.getType())) return;

        Location spawnLoc = target.getLocation().add(0, target.getHeight() + 1.5, 0);

        target.getWorld().spawn(spawnLoc, Arrow.class, arrow -> {
            arrow.setShooter(attacker);
            arrow.setDamage(50.0);
            arrow.setFireTicks(200);
            arrow.setVisibleByDefault(false);
            arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            arrow.setVelocity(new Vector(0, -1.5, 0));
            arrow.addScoreboardTag(ARROW_TAG);
        });
    }

    @EventHandler
    public void onArrowHit(ProjectileHitEvent event) {
        if (event.getEntity() instanceof Arrow arrow && arrow.getScoreboardTags().contains(ARROW_TAG)) {
            arrow.remove();
        }
    }
}
