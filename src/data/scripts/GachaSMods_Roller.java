package data.scripts;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.HullModEffect;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.plog.PlaythroughLog;
import com.fs.starfarer.api.impl.campaign.plog.SModRecord;
import com.fs.starfarer.api.loading.HullModSpecAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import org.apache.log4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static data.scripts.GachaSMods_ModPlugin.*;
import static data.scripts.GachaSMods_Utils.*;

/**
 * Picks the random s-mods. Hullmods from other mods may break on ships they weren't made for, even when they say they
 * fit, so everything they do here is guarded and each pick is tried out before the player gets it.
 */
public class GachaSMods_Roller {

    private static final Logger log = Global.getLogger(GachaSMods_Roller.class);

    // builds one random s-mod into the member's variant for each picked hullmod, and returns them
    static List<String> roll(FleetMemberAPI member, ShipAPI editedShip, List<String> picked, Set<String> excluded) {
        ShipVariantAPI variant = member.getVariant();
        // the seed only changes once a roll is confirmed, so reloading a save gives the same s-mod again
        Map<String, Object> saveData = Global.getSector().getPersistentData();
        String seedKey = SAVED_SEED + "_" + member.getId();
        Random random = new Random(getSeed(member.getId(), seedKey));
        List<String> rolled = new ArrayList<>();
        for (String pickedId : picked) {
            String id = rollOne(member, editedShip, excluded, random);
            if (id != null) {
                rolled.add(id);
                updateLog(member, pickedId, id);
                showMessage("Random s-mod: " + Global.getSettings().getHullModSpec(id).getDisplayName());
            } else if (pickedId.equals(RANDOM_SMOD_ID) && GachaSMods_RefitListener.refundStoryPoint()) {
                removeFromLog(member);
                showMessage("No s-mod fits this ship, story point refunded");
            } else {
                String kept = getFallback(variant, pickedId, excluded);
                if (kept != null) {
                    GachaSMods_RefitListener.buildIn(variant, kept);
                    rolled.add(kept);
                }
                showMessage("No random s-mod fits this ship");
            }
        }
        saveData.put(seedKey, random.nextLong());
        log.info("Rolled " + rolled + " instead of " + picked);
        return rolled;
    }

    // nothing fits in a swap that was already paid for: keep what was picked, or one of the old s-mods
    private static String getFallback(ShipVariantAPI variant, String pickedId, Set<String> swappedOut) {
        if (!pickedId.equals(RANDOM_SMOD_ID)) {
            return pickedId;
        }
        for (String id : swappedOut) {
            if (!variant.getSMods().contains(id)) {
                return id;
            }
        }
        return null;
    }

    private static String rollOne(FleetMemberAPI member, ShipAPI editedShip, Set<String> excluded, Random random) {
        // try hullmods on a copy of the ship. some hullmods already on it may not work on a copy, then leave them all out
        ShipVariantAPI base = member.getVariant().clone();
        GachaSMods_RefitListener.buildIn(base, RANDOM_SMOD_ID); // does nothing, but shows if a hullmod removes other s-mods
        ShipAPI ship = createShip(base, member);
        ShipAPI fitsOn = ship == null ? editedShip : ship;
        if (ship == null) {
            for (String id : new ArrayList<>(base.getHullMods())) {
                if (!id.equals(RANDOM_SMOD_ID) && !base.getHullSpec().getBuiltInMods().contains(id)) {
                    base.removePermaMod(id);
                    base.removeMod(id);
                }
            }
            ship = createShip(base, member);
        }
        WeightedRandomPicker<String> picker = new WeightedRandomPicker<>(random);
        for (String id : getValidHullMods(fitsOn, excluded)) {
            // without a copy to try them on, only trust the ones from the base game
            if (!member.getVariant().getPermaMods().contains(id)
                    && (ship != null || Global.getSettings().getHullModSpec(id).getSourceMod() == null)) {
                picker.add(id);
            }
        }
        while (!picker.isEmpty()) {
            String id = picker.pickAndRemove();
            if ((ship == null || worksOnCopy(base, ship.getVariant().getSMods(), member, id)) && buildIntoMember(member, id)) {
                return id;
            }
            log.warn("Skipped " + id + ", it doesn't work on this ship");
        }
        return null;
    }

    // only the hullmods the game itself would let you s-mod onto this ship
    public static List<String> getValidHullMods(ShipAPI ship, Collection<String> excluded) {
        List<String> valid = new ArrayList<>();
        for (HullModSpecAPI spec : Global.getSettings().getAllHullModSpecs()) {
            if (!excluded.contains(spec.getId()) && isValid(spec, ship)) {
                valid.add(spec.getId());
            }
        }
        return valid;
    }

    private static boolean isValid(HullModSpecAPI spec, ShipAPI ship) {
        String id = spec.getId();
        ShipVariantAPI variant = ship.getVariant();
        if (variant.getPermaMods().contains(id) // built into the variant
                || variant.getHullSpec().getBuiltInMods().contains(id) // built into the hull
                || id.startsWith(MOD_ID) // part of the mod
                || spec.isHidden()
                || spec.isHiddenEverywhere()
                || spec.hasTag(Tags.HULLMOD_DMOD)
                || spec.hasTag(ORIGINAL_NO_BUILD_IN) // can't be built in, e.g. Safety Overrides
                || BLACKLISTED_HULLMODS.contains(id)) {
            return false;
        }
        // never found as loot, so unless the player got it some other way it isn't meant for them
        if (spec.hasTag(Tags.HULLMOD_NO_DROP) && !spec.isAlwaysUnlocked()
                && !Global.getSector().getPlayerFaction().knowsHullMod(id)) {
            return false;
        }
        try {
            return spec.getEffect().getRequiredItem() == null // uses up an item, e.g. Shrouded Mantle
                    && spec.getEffect().isApplicableToShip(ship);
        } catch (Throwable t) { // including errors, e.g. for a class that is missing
            log.warn("Skipped " + id + ", checking whether it fits failed", t);
            return false;
        }
    }

    // a separate ship that is never shown or used, with the effects of all its hullmods. null if that isn't possible
    private static ShipAPI createShip(ShipVariantAPI variant, FleetMemberAPI member) {
        if (Global.getCombatEngine() == null) {
            return null;
        }
        try {
            ShipAPI ship = Global.getCombatEngine().createFXDrone(variant.clone());
            ship.setFleetMember(member);
            ship.setCaptain(member.getCaptain());
            return ship;
        } catch (Throwable t) {
            log.warn("Could not create a copy of the ship", t);
            return null;
        }
    }

    // goes through what the game does with a hullmod in the refit screen
    private static boolean worksOnCopy(ShipVariantAPI base, Collection<String> otherSMods, FleetMemberAPI member, String id) {
        ShipVariantAPI variant = base.clone();
        GachaSMods_RefitListener.buildIn(variant, id);
        ShipAPI ship = createShip(variant, member);
        if (ship == null) {
            return false;
        }
        try {
            HullModSpecAPI spec = Global.getSettings().getHullModSpec(id);
            HullModEffect effect = spec.getEffect();
            ShipAPI.HullSize size = ship.getHullSize();
            // again, since the copy only knows its fleet member after it was created
            effect.applyEffectsAfterShipCreation(ship, id);
            effect.advanceInCombat(ship, 0.0001f); // the refit screen does this too
            TooltipMakerAPI tooltip = Global.getSettings().createCustom(400f, 400f, null).createUIElement(400f, 400f, false);
            // same calls as the game's own hullmod tooltip
            effect.getUnapplicableReason(ship);
            String[] params = new String[10];
            for (int i = 0; i < params.length; i++) {
                params[i] = effect.getDescriptionParam(i, size, ship);
            }
            if (effect.shouldAddDescriptionToTooltip(size, ship, false)) {
                tooltip.addPara(spec.getDescriptionFormat(), 0f, Misc.getHighlightColor(), params);
            }
            effect.addPostDescriptionSection(tooltip, size, ship, 400f, false);
            if (effect.hasSModEffectSection(size, ship, false)) {
                effect.addSModSection(tooltip, size, ship, 400f, false, false);
            }
            // some hullmods take themselves or others off again
            ShipVariantAPI after = ship.getVariant();
            return after.getSMods().contains(id) && after.getHullMods().contains(id) && after.getSMods().containsAll(otherSMods);
        } catch (Throwable t) {
            log.warn("Trying " + id + " failed", t);
            return false;
        }
    }

    // builds the hullmod into the real ship, and takes it off again if it fails there
    private static boolean buildIntoMember(FleetMemberAPI member, String id) {
        ShipVariantAPI variant = member.getVariant();
        boolean wasInstalled = variant.hasHullMod(id);
        GachaSMods_RefitListener.buildIn(variant, id);
        try {
            member.updateStats();
            if (member.getFleetData() != null && member.getFleetData().getMembersListCopy().contains(member)) { // not for modules
                Global.getSettings().getHullModSpec(id).getEffect().advanceInCampaign(member, 0f);
            }
            if (variant.getSMods().contains(id)) {
                return true;
            }
        } catch (Throwable t) {
            log.warn("Updating the ship with " + id + " failed", t);
        }
        variant.removePermaMod(id);
        variant.removeMod(id);
        if (wasInstalled) {
            variant.addMod(id);
        }
        member.updateStats();
        return false;
    }

    private static long getSeed(String memberId, String seedKey) {
        Object saved = Global.getSector().getPersistentData().get(seedKey);
        if (saved instanceof Long) {
            return (Long) saved;
        }
        long seed = memberId.hashCode();
        if (Global.getSector().getSeedString() != null) {
            seed = seed * 31 + Global.getSector().getSeedString().hashCode();
        }
        return seed * 31 + Global.getSector().getPlayerPerson().getNameString().hashCode();
    }

    // the game logs what each story point was spent on, and looks it up when that s-mod is swapped out
    private static void updateLog(FleetMemberAPI member, String oldId, String newId) {
        for (SModRecord record : PlaythroughLog.getInstance().getSModsInstalled()) {
            if (record.getMember() == member) {
                Collections.replaceAll(record.getSMods(), oldId, newId);
            }
        }
    }

    private static void removeFromLog(FleetMemberAPI member) {
        Iterator<SModRecord> records = PlaythroughLog.getInstance().getSModsInstalled().iterator();
        while (records.hasNext()) {
            SModRecord record = records.next();
            if (record.getMember() == member && record.getSMods().contains(RANDOM_SMOD_ID)) {
                records.remove();
            }
        }
    }

    private static void showMessage(String text) {
        Global.getSector().getCampaignUI().getMessageDisplay().addMessage(text);
    }
}
