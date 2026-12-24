package data.scripts;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CoreUITabId;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.CharacterStatsRefreshListener;
import com.fs.starfarer.api.campaign.listeners.CoreUITabListener;
import com.fs.starfarer.api.campaign.listeners.RefitScreenListener;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import data.hullmods.GachaSMods_randomSMod;
import data.hullmods.GachaSMods_removeSMods;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static data.scripts.GachaSMods_ModPlugin.*;
import static data.scripts.GachaSMods_Utils.*;

/**
 * Handles changing a ship's s-mods for credits at a colony with heavy industry (added in 0.98.5a).
 * That dialog ignores the no_build_in tag, so instead of blocking the player's pick it is turned into a {Random S-Mod}.
 * <p>
 * It works because the refit screen puts the variant being edited on the fleet member while it refreshes the
 * character stats, so the edited variant is reachable from reportAboutToRefreshCharacterStatEffects().
 */
public class GachaSMods_SwapListener implements CharacterStatsRefreshListener, RefitScreenListener, CoreUITabListener {

    private static final Logger log = Global.getLogger(GachaSMods_SwapListener.class);

    // s-mods taken off in the ongoing swap. they can't be rolled, since swapping an s-mod for itself can't be confirmed
    public static final Set<String> SWAPPED_OUT = new HashSet<>();

    // s-mods each ship had when it was last saved, by fleet member id
    private final Map<String, Set<String>> savedSMods = new HashMap<>();
    // ships that were given {Random S-Mod} by a swap, so that it can be taken off again
    private final Set<String> givenRandomSMod = new HashSet<>();

    private static boolean shouldRandomizeSwaps() {
        return RANDOMIZE_SMOD_SWAPS && !ALLOW_STANDARD_SMODS && !DISABLE_RANDOM_SMODS;
    }

    @Override
    public void reportAboutToOpenCoreTab(CoreUITabId tab, Object param) {
        savedSMods.clear(); // s-mods may have changed outside the refit screen
        SWAPPED_OUT.clear();
    }

    @Override
    public void reportAboutToRefreshCharacterStatEffects() {
        if (Global.getSector() == null || Global.getSector().getPlayerFleet() == null) {
            return;
        }
        SWAPPED_OUT.clear();
        for (FleetMemberAPI member : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()) {
            ShipVariantAPI variant = member.getVariant();
            if (variant == null || member.isFighterWing()) {
                continue;
            }
            Set<String> saved = savedSMods.get(member.getId());
            if (saved == null) {
                savedSMods.put(member.getId(), new HashSet<>(variant.getSMods()));
                continue;
            }
            Set<String> removed = new LinkedHashSet<>(saved);
            removed.removeAll(variant.getSMods());
            SWAPPED_OUT.addAll(removed);
            if (shouldRandomizeSwaps()) {
                updateSwap(member, variant, saved, removed);
            }
            // the roll is over, whether confirmed or cancelled
            if (!GachaSMods_randomSMod.isRollPending() && !variant.getSMods().contains(RANDOM_SMOD_ID)
                    && givenRandomSMod.remove(member.getId())) {
                variant.removeMod(RANDOM_SMOD_ID);
            }
        }
    }

    private void updateSwap(FleetMemberAPI member, ShipVariantAPI variant, Set<String> saved, Set<String> removed) {
        // cancelling puts swapped out s-mods back on the lists of s-mods, but not on the list of hullmods
        for (String id : variant.getSMods()) {
            if (!variant.hasHullMod(id)) {
                variant.addMod(id);
            }
        }

        if (removed.isEmpty()) {
            return; // s-mods can only be taken off by a swap (or by {Remove S-Mod}, which adds nothing this would act on)
        }

        List<String> picked = new ArrayList<>();
        for (String id : variant.getSMods()) {
            if (!saved.contains(id) && !id.startsWith(MOD_ID) && !GachaSMods_randomSMod.isPendingRoll(id)) {
                picked.add(id);
            }
        }
        for (String id : picked) {
            log.info("Swapping in a random s-mod instead of " + id);
            variant.removePermaMod(id);
            variant.addMod(id); // back to the regular hullmod it was
            if (!variant.hasHullMod(RANDOM_SMOD_ID)) {
                givenRandomSMod.add(member.getId());
            }
            variant.addPermaMod(RANDOM_SMOD_ID, true); // rolls the next time the ship is created, i.e. right away
        }

        // the old s-mod would otherwise stay on as a regular hullmod, and its OP cost could make confirming impossible
        if (!picked.isEmpty() || GachaSMods_randomSMod.isRollPending()) {
            for (String id : removed) {
                variant.removeMod(id);
            }
        }
    }

    @Override
    public void reportRefreshedCharacterStatEffects() {
    }

    // swaps don't cost story points, so this is what tells the hullmods that their changes were confirmed
    @Override
    public void reportFleetMemberVariantSaved(FleetMemberAPI member, MarketAPI dockedAt) {
        ShipVariantAPI variant = member.getVariant();
        savedSMods.put(member.getId(), new HashSet<>(variant.getSMods()));
        SWAPPED_OUT.clear();
        GachaSMods_randomSMod.confirmRoll(member.getId(), variant);
        GachaSMods_removeSMods.confirmRemoval(member.getId(), variant);
        if (givenRandomSMod.contains(member.getId())) {
            variant.removeMod(RANDOM_SMOD_ID); // the refit screen's own copy is cleaned up on its next refresh
        }
    }
}
