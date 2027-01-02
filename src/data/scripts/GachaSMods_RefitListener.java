package data.scripts;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.CharacterStatsRefreshListener;
import com.fs.starfarer.api.campaign.listeners.RefitScreenListener;
import com.fs.starfarer.api.characters.MutableCharacterStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;

import java.util.HashSet;
import java.util.Set;

import static data.scripts.GachaSMods_Utils.*;

/**
 * Replaces {Random S-Mod} with a random s-mod, at the moment the player confirms building it in. Until then nothing is
 * rolled, so there is nothing to see. This covers building it in for a story point, and swapping another s-mod for it
 * for credits at a colony with heavy industry.
 * <p>
 * The hullmod dialog asks every known hullmod whether to show itself, when it opens and after every click. {Random
 * S-Mod} uses that to pass on what is being edited, which works for ships and for the modules of a ship alike.
 */
public class GachaSMods_RefitListener implements CharacterStatsRefreshListener, RefitScreenListener {

    // the ship or module being edited and the refit screen's own copy of its variant. null until a dialog is opened
    private static ShipAPI editedShip = null;
    private static ShipVariantAPI edited = null;
    // s-mods that variant had when it was last saved
    private static final Set<String> savedSMods = new HashSet<>();
    // swapped out s-mods that were taken off the ship, to be put back if the player changes their mind
    private static final Set<String> takenOff = new HashSet<>();
    private static int storyPoints;
    private static long bonusXp, deferredBonusXp;

    public GachaSMods_RefitListener() {
        editedShip = null; // may be left over from another save
        edited = null;
    }

    // called when a hullmod dialog opens and after every click in it
    public static void setEdited(ShipAPI ship) {
        GachaSMods_BuildInBlocker.block(); // in case the refit screen opened some other way
        editedShip = ship;
        rememberStoryPoints();
        if (ship.getVariant() == edited) {
            return;
        }
        edited = ship.getVariant();
        savedSMods.clear();
        savedSMods.addAll(edited.getSMods());
        takenOff.clear();
    }

    // what the player has before spending, for refundStoryPoint()
    private static void rememberStoryPoints() {
        MutableCharacterStatsAPI stats = Global.getSector().getPlayerStats();
        storyPoints = stats.getStoryPoints();
        bonusXp = stats.getBonusXp();
        deferredBonusXp = stats.getDeferredBonusXp();
    }

    private static Set<String> getRemoved(ShipVariantAPI variant) {
        Set<String> removed = new HashSet<>(savedSMods);
        removed.removeAll(variant.getSMods());
        return removed;
    }

    private static boolean isPicked(ShipVariantAPI variant) {
        return variant.getSMods().contains(RANDOM_SMOD_ID);
    }

    // the refit screen calls this after every change. a swapped out s-mod stays on the ship as a regular hullmod, and
    // its OP cost could make confirming impossible. it won't be kept, so take it off as soon as {Random S-Mod} is picked
    @Override
    public void reportAboutToRefreshCharacterStatEffects() {
        if (edited == null) {
            return;
        }
        if (isPicked(edited)) {
            for (String id : getRemoved(edited)) {
                if (edited.hasHullMod(id)) {
                    edited.removeMod(id);
                    takenOff.add(id);
                }
            }
        } else {
            for (String id : takenOff) {
                edited.addMod(id);
            }
            takenOff.clear();
        }
    }

    @Override
    public void reportRefreshedCharacterStatEffects() {
    }

    // called when the player confirms. for a module, the member is a stand-in that the refit screen made for it
    @Override
    public void reportFleetMemberVariantSaved(FleetMemberAPI member, MarketAPI dockedAt) {
        if (isPicked(member.getVariant())) {
            // another mod's own window may have built it in, without the game's dialog that passes on what is edited
            ShipAPI ship = GachaSMods_RefitScreen.getShip();
            if (ship != null && ship.getVariant() != edited) {
                setEdited(ship);
            }
        }
        if (edited == null || !member.getId().equals(editedShip.getFleetMemberId())) {
            return;
        }
        ShipVariantAPI variant = member.getVariant();
        boolean picked = isPicked(variant);
        if (picked) {
            Set<String> removed = getRemoved(variant);
            takeOff(variant, removed);
            String rolled = GachaSMods_Roller.roll(member, editedShip, removed);
            // the saved variant is a copy, so the one in the refit screen needs the same changes
            takeOff(edited, removed);
            if (rolled != null) {
                buildIn(edited, rolled);
            }
        }
        savedSMods.clear();
        savedSMods.addAll(variant.getSMods());
        takenOff.clear();
        rememberStoryPoints();
        if (picked) {
            GachaSMods_RefitScreen.redraw();
        }
    }

    // takes off the swapped out s-mods, and makes {Random S-Mod} the regular hullmod it was
    private static void takeOff(ShipVariantAPI variant, Set<String> removed) {
        for (String id : removed) {
            variant.removeMod(id);
        }
        variant.removePermaMod(RANDOM_SMOD_ID);
        variant.addMod(RANDOM_SMOD_ID);
    }

    // gives back the story point just spent, and takes back the bonus XP that came with it. false if none was spent
    static boolean refundStoryPoint() {
        MutableCharacterStatsAPI stats = Global.getSector().getPlayerStats();
        if (stats.getStoryPoints() >= storyPoints) {
            return false;
        }
        stats.addStoryPoints(1);
        stats.setBonusXp(bonusXp);
        stats.setDeferredBonusXp(deferredBonusXp);
        return true;
    }

    static void buildIn(ShipVariantAPI variant, String id) {
        variant.removeMod(id); // may be on the ship as a regular hullmod
        variant.addPermaMod(id, true);
    }
}
