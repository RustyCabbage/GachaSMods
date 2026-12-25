package data.scripts;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.CharacterStatsRefreshListener;
import com.fs.starfarer.api.campaign.listeners.RefitScreenListener;
import com.fs.starfarer.api.characters.MutableCharacterStatsAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static data.scripts.GachaSMods_ModPlugin.*;
import static data.scripts.GachaSMods_Utils.*;

/**
 * Replaces newly built in s-mods with random ones, at the moment the player confirms them. Until then nothing is
 * rolled, so there is nothing to see. This covers building in {Random S-Mod} for a story point, and changing s-mods
 * for credits at a colony with heavy industry, where whatever the player picked is replaced.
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
    // as of the last click in the dialog. other mods can change s-mods too, and those changes are none of our business
    private static final Set<String> dialogSMods = new HashSet<>();
    private static int storyPoints;
    private static long bonusXp, deferredBonusXp;
    private static float credits;

    public GachaSMods_RefitListener() {
        editedShip = null; // may be left over from another save
        edited = null;
    }

    // called when a hullmod dialog opens and after every click in it
    public static void setEdited(ShipAPI ship) {
        editedShip = ship;
        dialogSMods.clear();
        dialogSMods.addAll(ship.getVariant().getSMods());
        MutableCharacterStatsAPI stats = Global.getSector().getPlayerStats();
        storyPoints = stats.getStoryPoints();
        bonusXp = stats.getBonusXp();
        deferredBonusXp = stats.getDeferredBonusXp();
        credits = getCredits();
        if (ship.getVariant() == edited) {
            return;
        }
        edited = ship.getVariant();
        savedSMods.clear();
        savedSMods.addAll(edited.getSMods());
        takenOff.clear();
    }

    private static Set<String> getRemoved(ShipVariantAPI variant) {
        Set<String> removed = new HashSet<>(savedSMods);
        removed.removeAll(variant.getSMods());
        return removed;
    }

    private static boolean isSwap(ShipVariantAPI variant) {
        return RANDOMIZE_SMOD_SWAPS && dialogSMods.equals(variant.getSMods()) && !getRemoved(variant).isEmpty();
    }

    // the game takes the credits right before it saves the ship
    private static boolean isPaidFor(ShipVariantAPI variant) {
        float cost = Global.getSettings().getFloat("changeSmodsCost_" + variant.getHullSize().name());
        return credits - getCredits() >= cost * 0.9f; // large amounts of credits are not exact
    }

    private static float getCredits() {
        return Global.getSector().getPlayerFleet().getCargo().getCredits().get();
    }

    // the new s-mods that a random one should replace
    private static List<String> getPicked(ShipVariantAPI variant, boolean swapping) {
        List<String> picked = new ArrayList<>();
        for (String id : variant.getSMods()) {
            if (!savedSMods.contains(id) && (id.equals(RANDOM_SMOD_ID) || swapping)) {
                picked.add(id);
            }
        }
        return picked;
    }

    // the refit screen calls this after every change. a swapped out s-mod stays on the ship as a regular hullmod, and
    // its OP cost could make confirming impossible. it won't be kept, so take it off as soon as something is picked
    @Override
    public void reportAboutToRefreshCharacterStatEffects() {
        if (edited == null) {
            return;
        }
        if (isSwap(edited) && !getPicked(edited, true).isEmpty()) {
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
        if (edited == null || !member.getId().equals(editedShip.getFleetMemberId())) {
            return;
        }
        ShipVariantAPI variant = member.getVariant();
        Set<String> removed = getRemoved(variant);
        boolean swap = isSwap(variant) && isPaidFor(variant);
        List<String> picked = getPicked(variant, swap);
        if (!picked.isEmpty()) {
            Set<String> dropped = swap ? removed : new HashSet<String>();
            takeOff(variant, picked, dropped);
            List<String> rolled = GachaSMods_Roller.roll(member, editedShip, picked, removed);
            // the saved variant is a copy, so the one in the refit screen needs the same changes
            takeOff(edited, picked, dropped);
            for (String id : rolled) {
                buildIn(edited, id);
            }
        }
        savedSMods.clear();
        savedSMods.addAll(variant.getSMods());
        takenOff.clear();
        if (!picked.isEmpty()) {
            GachaSMods_RefitScreen.redraw();
        }
    }

    private static void takeOff(ShipVariantAPI variant, List<String> picked, Set<String> dropped) {
        for (String id : dropped) {
            variant.removeMod(id);
        }
        for (String id : picked) {
            variant.removePermaMod(id);
            variant.addMod(id); // back to the regular hullmod it was
        }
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
