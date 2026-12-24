package data.hullmods;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.loading.HullModSpecAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import data.scripts.GachaSMods_SwapListener;
import org.apache.log4j.Logger;

import java.awt.*;
import java.util.*;

import static data.scripts.GachaSMods_ModPlugin.*;
import static data.scripts.GachaSMods_Utils.*;

public class GachaSMods_randomSMod extends BaseHullMod {

    private static final Logger log = Global.getLogger(GachaSMods_randomSMod.class);
    // yeah, yeah they only instantiate once per class blah blah blah
    // they're updated/cleared any time they're used anyways
    private static final ArrayList<String> addedMods = new ArrayList<>(); // cleared every time upon confirm or cancel
    // rolled s-mods that were already installed as regular hullmods, so that cancelling leaves them on the ship
    private static final ArrayList<String> alreadyInstalledMods = new ArrayList<>(); // cleared together with addedMods

    // a random s-mod has been rolled, but neither confirmed nor cancelled yet
    public static boolean isRollPending() {
        return !addedMods.isEmpty();
    }

    public static boolean isPendingRoll(String hullModId) {
        return addedMods.contains(hullModId);
    }

    // called when the refit screen saves a variant. does nothing unless that variant has the pending roll built in
    public static void confirmRoll(String fleetMemberId, ShipVariantAPI variant) {
        if (Collections.disjoint(variant.getSMods(), addedMods)) {
            return;
        }
        log.info("S-modding confirmed");
        addedMods.clear();
        alreadyInstalledMods.clear();
        Map<String, Object> saveData = Global.getSector().getPersistentData();
        saveData.put(SHOULD_LOAD_SEED + "_" + fleetMemberId, false);
        saveData.put(SAVED_SEED + "_" + fleetMemberId, saveData.get(TEMP_SEED + "_" + fleetMemberId));
    }

    @Override
    public void applyEffectsAfterShipCreation(ShipAPI ship, String id) {
        // initialize all these dumb variables
        ShipVariantAPI variant = ship.getVariant();
        Map<String, Object> saveData = Global.getSector().getPersistentData();
        String seedKey = null, loadKey = null, tempSeedKey = null;
        Random random = new Random();
        long savedSeed = random.nextLong();
        long tempSeed = savedSeed;
        boolean shouldLoadSeed;

        //frick u tim
        if (!ship.getVariant().getHullMods().toArray()[ship.getVariant().getHullMods().size() - 1].toString().equals(spec.getId())) {
            ship.getVariant().removeMod(spec.getId());
            ship.getVariant().addMod(spec.getId());
        }

        // this stuff should only have a unique result once per ship so shouldn't cause any issues
        if (ship.getFleetMemberId() != null) {
            seedKey = SAVED_SEED + "_" + ship.getFleetMemberId();
            loadKey = SHOULD_LOAD_SEED + "_" + ship.getFleetMemberId();
            tempSeedKey = TEMP_SEED + "_" + ship.getFleetMemberId();
            if (saveData.get(loadKey) == null) {
                saveData.put(loadKey, true);
                //log.info("initializing load key");
            }
            if (saveData.get(tempSeedKey) == null) {
                saveData.put(tempSeedKey, tempSeed);
                //log.info("initializing seed key");
            } else {
                tempSeed = (long) saveData.get(tempSeedKey); // gotta do this or there are problems when saving the temp seed
            }
        }

        // main script that fires when the hullmod has been s-modded
        if (variant.getSMods().contains(spec.getId())) {
            // anti-save scum stuff
            // essentially it had to be done in this roundabout way to make certain of 3 things:
            // 1. seed changes every time you confirm (so if you restore a d-mod you can still get new s-mods)
            // 2. s-modding one at a time has the same effect as s-modding everything at once
            // 3. s-modding is consistent when taking the hullmod on/off and stuff
            //    (so it can only update when in the process of s-modding so there's a bunch of ugly initialization stuff)
            savedSeed = getSeed(ship, seedKey);
            // replace temp seed with the saved seed if told to (i.e. just after a cancellation process), else continue the temp seed chain
            shouldLoadSeed = (boolean) saveData.get(loadKey);
            if (shouldLoadSeed) {
                tempSeed = savedSeed;
                saveData.put(loadKey, false);
                //log.info("Loaded seed " + tempSeed);
            } else {
                tempSeed = (long) saveData.get(tempSeedKey);
            }
            random = new Random(tempSeed); // create new random based on the temp seed. it will either be the saved seed or the continued temp seed chain
            tempSeed = random.nextLong(); // shuffles to the next long every time the hullmod is s-modded.
            saveData.put(tempSeedKey, tempSeed); // save to continue the chain
            //log.info("Next seed " + tempSeed);
            // dumb way to continue checks during confirmation screen, because otherwise the script stops when it's removed
            // also I don't make it a non-s-mod perma-mod because then you can't s-mod multiple times in a row
            variant.removePermaMod(spec.getId());
            variant.addMod(spec.getId());

            // choose the hullmod to s-mod
            WeightedRandomPicker<String> picker = new WeightedRandomPicker<>(random);
            picker.addAll(getValidHullMods(ship));
            String chosenSModId = picker.pick();
            log.info("Picked " + chosenSModId);
            // null if nothing is available, in which case nothing is built in
            if (chosenSModId != null) {
                if (variant.hasHullMod(chosenSModId)) {
                    alreadyInstalledMods.add(chosenSModId);
                }
                variant.removeMod(chosenSModId);
                variant.addPermaMod(chosenSModId, true);

                // remember it until the s-mod process is confirmed or cancelled
                addedMods.add(chosenSModId);
            }
        }

        // will usually do nothing, exceptions being when it has been s-modded / s-modding has been cancelled
        // had to be done because the confirmation screen also fires this script
        // meaning weird stuff would happen when you cancel the s-modding process
        if (variant.getNonBuiltInHullmods().contains(spec.getId())) {
            // in the case that the player cancels the s-mod process, or deselects some of the rolled s-mods
            // those s-mods will become regular mods which must be removed. any other rolls are still pending
            ArrayList<String> cancelledMods = new ArrayList<>(addedMods);
            cancelledMods.retainAll(variant.getNonBuiltInHullmods());
            if (!cancelledMods.isEmpty()) {
                log.info("S-modding cancelled: " + cancelledMods);
                for (String cancelledModId : cancelledMods) {
                    if (!alreadyInstalledMods.contains(cancelledModId)) {
                        variant.removeMod(cancelledModId);
                    }
                }
                addedMods.removeAll(cancelledMods);
                alreadyInstalledMods.removeAll(cancelledMods);
                saveData.put(loadKey, true); // load back the old seed on next attempt
                //variant.removeMod(spec.getId()); // kind of annoying to have to re-add repeatedly
            }
            // confirming is handled by confirmRoll(), called by GachaSMods_SwapListener when the refit screen saves the variant
            // (used to check that story points were spent, but swapping s-mods costs credits instead)
            // for some reason this doesn't work - gets re-added some point after this step,
            // and I can't find any way of removing it, like what the heck. RIP
            // update: it gets removed upon switching away to another ship, but will remain with any action that checks the variant
            // (i.e. anything that isn't swapping to another ship or leaving the refit screen)
            // the inconsistency is probably more annoying than just leaving the hullmod there, so commented out it is
            // variant.removeMod(spec.getId());
        }
    }

    @Override
    public Color getNameColor() {
        return Misc.getHighlightColor();
    }

    // Loads the seed entry for a given ship, or creates it if none exists
    public static long getSeed(ShipAPI ship, String seedKey) {
        long seed = new Random().nextLong();
        if (Global.getSector().getPersistentData().get(seedKey) != null) {
            seed = (long) Global.getSector().getPersistentData().get(seedKey);
            //log.info("Loaded seed key entry: " + seed);
        } else {
            if (Global.getSector().getSeedString() != null) {
                seed = Global.getSector().getSeedString().hashCode();
            }
            if (!Global.getSector().getPlayerPerson().getNameString().isEmpty()) {
                seed *= Global.getSector().getPlayerPerson().getNameString().hashCode();
            }
            if (ship.getFleetMemberId() != null) {
                seed *= ship.getFleetMemberId().hashCode();
            }
            Global.getSector().getPersistentData().put(seedKey, seed);
            //log.info("Created seed key entry: " + seed);
        }
        return seed;
    }

    // only the hullmods the game itself would let you s-mod onto this ship
    public static ArrayList<String> getValidHullMods(ShipAPI ship) {
        ShipVariantAPI variant = ship.getVariant();
        ArrayList<String> validHullModIds = new ArrayList<>();
        for (HullModSpecAPI hullModSpec : Global.getSettings().getAllHullModSpecs()) {
            String hullModId = hullModSpec.getId();
            // skip if:
            if (variant.getPermaMods().contains(hullModId) // built into the variant
                    || variant.getHullSpec().getBuiltInMods().contains(hullModId) // built into the hull
                    || hullModId.startsWith(MOD_ID) // part of the mod
                    || hullModSpec.isHidden()
                    || hullModSpec.isHiddenEverywhere()
                    || hullModSpec.hasTag(Tags.HULLMOD_DMOD)
                    || hullModSpec.hasTag(ORIGINAL_NO_BUILD_IN) // can't be built in, e.g. Safety Overrides
                    || hullModSpec.getEffect().getRequiredItem() != null // uses up an item, e.g. Shrouded Mantle
                    || BLACKLISTED_HULLMODS.contains(hullModId) // blacklisted
                    || GachaSMods_SwapListener.SWAPPED_OUT.contains(hullModId) // being swapped out
                    || !hullModSpec.getEffect().isApplicableToShip(ship) // done last because of potential crashes
            ) {
                continue;
            }
            validHullModIds.add(hullModId);
        }
        log.info("Valid hull mods: " + validHullModIds);
        return validHullModIds;
    }
}
