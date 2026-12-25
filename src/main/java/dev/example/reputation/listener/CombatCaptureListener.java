package dev.example.reputation.listener;

import dev.example.reputation.ReputationPlugin;
import dev.example.reputation.command.Emeralds;
import dev.example.reputation.command.Money;
import dev.example.reputation.domain.CombatCapturePolicy;
import dev.example.reputation.domain.PlayerAggressionPolicy;
import dev.example.reputation.domain.RedemptionSettings;
import dev.example.reputation.domain.ReputationCategory;
import dev.example.reputation.domain.ReputationTarget;
import dev.example.reputation.domain.Settlement;
import dev.example.reputation.domain.StandingTier;
import dev.example.reputation.service.ProvocationTracker;
import dev.example.reputation.service.BountyBook.Reward;
import dev.example.worldcore.api.Notice;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.Optional;

/** Captures PvP hits (direct and indirect), PvP kills, and settlement-defense kills into reputation changes. */
public final class CombatCaptureListener implements Listener {

    private final ReputationPlugin plugin;
    private final ProvocationTracker provocations = new ProvocationTracker();

    public CombatCaptureListener(ReputationPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageEvent event) {
        if (!Harm.hurts(event)) {
            return;
        }
        if (!(event.getEntity() instanceof Player victim)
                || !(plugin.attackers().responsible(event) instanceof Player attacker)
                || plugin.worldLink().isLawless(victim.getLocation())) {
            return;
        }
        if (attacker.equals(victim) || provocations.hit(attacker.getUniqueId(), victim.getUniqueId(),
                System.currentTimeMillis(), plugin.settings().limits().selfDefenseMillis())
                || plugin.wanted().isWanted(victim.getUniqueId())) {
            return;
        }
        CaptureApplier.apply(plugin.service(),
                CombatCapturePolicy.onPlayerAttack(attacker.getUniqueId(), victim.getUniqueId(),
                        plugin.settings().eventCapture().combat()),
                plugin.getLogger());
        protectorOf(victim).ifPresent(s -> CaptureApplier.apply(plugin.service(),
                PlayerAggressionPolicy.onPlayerHurt(attacker.getUniqueId(), s.id(),
                        plugin.settings().eventCapture().playerAggression()),
                plugin.getLogger()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player attacker = plugin.attackers().killerOf(victim);
        if (attacker == null || attacker.equals(victim)) {
            return;
        }
        boolean wanted = plugin.wanted().isWanted(victim.getUniqueId());
        if (wanted && !Exemptions.isExempt(attacker)) {
            payBounty(attacker, victim);
        }
        if (wanted || plugin.worldLink().isLawless(victim.getLocation())
                || provocations.isSelfDefense(attacker.getUniqueId(), victim.getUniqueId(),
                System.currentTimeMillis(), plugin.settings().limits().selfDefenseMillis())) {
            return;
        }
        CaptureApplier.apply(plugin.service(),
                CombatCapturePolicy.onPlayerKill(attacker.getUniqueId(), victim.getUniqueId(),
                        plugin.settings().eventCapture().combat()),
                plugin.getLogger());
        protectorOf(victim).ifPresent(s -> CaptureApplier.apply(plugin.service(),
                PlayerAggressionPolicy.onPlayerKilled(attacker.getUniqueId(), s.id(),
                        plugin.settings().eventCapture().playerAggression()),
                plugin.getLogger()));
    }

    /** The settlement that minds this player being attacked where they stand; none minds for its outlaws. */
    private Optional<Settlement> protectorOf(Player victim) {
        return plugin.locator().at(victim.getLocation())
                .filter(s -> plugin.service().tier(victim.getUniqueId(), s.id(), System.currentTimeMillis())
                        != StandingTier.OUTLAW);
    }

    private void payBounty(Player killer, Player victim) {
        // Someone's arrow can still kill after they left; the bounty then stays for the next one.
        if (!killer.isConnected()) {
            return;
        }
        Reward total = plugin.bounties().total(victim.getUniqueId());
        if (total.isEmpty()) {
            return;
        }
        boolean moneyPaid = Money.give(killer, total.money(), plugin.worldLink());
        if (!moneyPaid) {
            plugin.getLogger().warning("The economy could not pay " + killer.getName() + " the " + total.money()
                    + " on " + victim.getName() + ", so it stays for the next one.");
        }
        Reward reward = plugin.bounties().claim(victim.getUniqueId(), moneyPaid);
        if (reward.isEmpty()) {
            return;
        }
        plugin.saveBounties();
        Emeralds.give(killer, reward.emeralds());
        killer.saveData(); // as promptly as the bounty, or a crash could lose the emeralds
        Component news = Component.text(killer.getName() + " collected the bounty of "
                + Money.describe(reward, plugin.worldLink()) + " on " + victim.getName() + ".", NamedTextColor.GOLD);
        plugin.worldLink().publish((plugin.settings().wanted().announce()
                ? Notice.newsForEveryone().about(killer.getUniqueId(), victim.getUniqueId())
                : Notice.answer(killer)).chat(news));
        plugin.wanted().refresh(victim.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMonsterDeath(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (!(victim instanceof Enemy) || !(victim.getKiller() instanceof Player defender)
                || Exemptions.isExempt(defender) || plugin.worldLink().isLawless(victim.getLocation())) {
            return;
        }
        Optional<Settlement> settlement = plugin.locator().at(victim.getLocation());
        long now = System.currentTimeMillis();
        if (settlement.isEmpty() || !plugin.settings().eventCapture().combat().enabled()
                || !plugin.limiter().tryUse("defend", defender.getUniqueId(), settlement.get().id(),
                        plugin.settings().limits().defendsPerDay(), now)) {
            return;
        }
        String settlementId = settlement.get().id();
        CaptureApplier.apply(plugin.service(),
                CombatCapturePolicy.onDefendSettlement(defender.getUniqueId(), settlementId,
                        plugin.settings().eventCapture().combat()),
                plugin.getLogger());
        RedemptionSettings redemption = plugin.settings().redemption();
        if (redemption.defendPoints() > 0) {
            plugin.service().redeem(defender.getUniqueId(), ReputationTarget.settlement(settlementId),
                    ReputationCategory.HOSTILITY, redemption.defendPoints(), "defend-settlement", now);
        }
    }
}
