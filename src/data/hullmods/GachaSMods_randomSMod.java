package data.hullmods;

import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.loading.HullModSpecAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import data.scripts.GachaSMods_SwapListener;
import org.apache.log4j.Logger;

import java.awt.*;
import java.util.*;

import static data.scripts.GachaSMods_ModPlugin.*;
import static data.scripts.GachaSMods_Utils.*;

// todo if you roll a hullmod you've got equipped it will be guessable, lame

public class GachaSMods_randomSMod extends BaseHullMod {

    private static final Logger log = Global.getLogger(GachaSMods_randomSMod.class);
    // tags used to fix up hullmods I messed with
    private static final String
            SHOULD_BE_HIDDEN = MOD_ID + "_" + "shouldBeHidden",
            SHOULD_BE_HIDDEN_EVERYWHERE = MOD_ID + "_" + "shouldBeHiddenEverywhere";
    // used to randomize OP costs
    private static final int RANDOM_COST_MIN = 2, RANDOM_COST_MAX = 10; // (multiplied by 1/2/3/5 depending on ship size)
    private static final String
            FRIGATE_CODE = "ff",
            DESTROYER_CODE = "dd",
            CRUISER_CODE = "cc",
            CAPITAL_SHIP_CODE = "bb";
    // if your hullmod costs over 9999 i'll kill you
    private static final String OP_COST_REGEX = "^(" + MOD_ID + ")" + "_"
            + "(" + FRIGATE_CODE + "|" + DESTROYER_CODE + "|" + CRUISER_CODE + "|" + CAPITAL_SHIP_CODE + ")" + "_"
            + "([0-9]$|[1-9][0-9]$|[1-9][0-9][0-9]$|[1-9][0-9][0-9][0-9])$";
    // externalized strings
    private final String
            HULLMOD_CONFLICT = getString("gachaConflict"), // "Incompatible with "
            AT_S_MOD_LIMIT = getString("randomInapplicable"); // "Ship is at the built-in hullmod limit"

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
        for (String addedModId : addedMods) {
            restoreHullMod(addedModId); // fix any changes made earlier
        }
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
        // these will be replaced if noSaveScumming is enabled, else they don't matter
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
            } else if (NO_SAVE_SCUMMING) {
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
            if (NO_SAVE_SCUMMING) {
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
            } else {
                random = new Random(); // this shouldn't be necessary? but just in case
            }
            // dumb way to continue checks during confirmation screen, because otherwise the script stops when it's removed
            // also I don't make it a non-s-mod perma-mod because then you can't s-mod multiple times in a row
            variant.removePermaMod(spec.getId());
            variant.addMod(spec.getId());

            // choose the hullmod to s-mod
            String chosenSModId = populatePicker(SELECTION_MODE, random, ship).pick(random);
            log.info("Picked " + chosenSModId);
            // null if nothing is available, in which case nothing is built in
            if (chosenSModId != null) {
                // randomizes the cost, so you can't predict the hullmod based on the xp cost
                randomizeOPCost(Global.getSettings().getHullModSpec(chosenSModId), ship.getHullSize(), random);

                if (variant.hasHullMod(chosenSModId)) {
                    alreadyInstalledMods.add(chosenSModId);
                }
                variant.removeMod(chosenSModId);
                variant.addPermaMod(chosenSModId, true);

                // add to a list of mods to fix up after confirming/cancelling the s-mod process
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
                    restoreHullMod(cancelledModId); // fix any changes made earlier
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
    public boolean isApplicableToShip(ShipAPI ship) {
        return !shipHasOtherModInCategory(ship, spec.getId(), MOD_ID);
    }

    @Override
    public String getUnapplicableReason(ShipAPI ship) {
        if (ship.getVariant().getSMods().size() >= Misc.getMaxPermanentMods(ship)) {
            return AT_S_MOD_LIMIT;
        }
        if (shipHasOtherModInCategory(ship, spec.getId(), MOD_ID)) {
            return HULLMOD_CONFLICT + getOtherModsInCategory(ship, spec.getId(), MOD_ID);
        }
        return null;
    }

    @Override
    public Color getNameColor() {
        return Misc.getHighlightColor();
    }

    @Override
    public void addPostDescriptionSection(TooltipMakerAPI tooltip, ShipAPI.HullSize hullSize, ShipAPI ship, float width, boolean isForModSpec) {
        float PAD = 10f;
        if (LOADING_FAILED) {
            tooltip.addSectionHeading(getString("loadingFailedHeading"),
                    Misc.getNegativeHighlightColor(), Misc.getGrayColor(), Alignment.MID, PAD);
            tooltip.addPara(getString("attemptingToLoad"), PAD, Misc.getNegativeHighlightColor(), attemptingToLoad);
        }
        String headingText, descriptionText;
        String CHEAP_PROB = null, STANDARD_PROB = null;
        switch (SELECTION_MODE) {
            case PROPORTIONAL_CODE:
                headingText = getString("randomPRMode"); // "PROPORTIONAL MODE"
                descriptionText = getString("randomPRDesc"); // "Hullmods are selected with probability of selection proportional to their OP cost."
                break;
            case TRUE_GACHA_CODE:
                headingText = getString("randomTGMode"); // "TRUE GACHA MODE"
                float SUM = TG_CHEAP_MULT + TG_STANDARD_MULT;
                CHEAP_PROB = String.format("%.1f", TG_CHEAP_MULT / SUM * 100) + "%";
                STANDARD_PROB = String.format("%.1f", TG_STANDARD_MULT / SUM * 100) + "%";
                descriptionText = getString("randomTGDesc");
                break;
            default: // case CL
                headingText = getString("randomCLMode"); // "CLASSIC MODE"
                descriptionText = getString("randomCLDesc"); // "Hullmods are selected with uniform probability of selection."
        }
        tooltip.addSectionHeading(headingText, Alignment.MID, PAD);
        if (SELECTION_MODE.equals(TRUE_GACHA_CODE)) {
            tooltip.addPara(getString("randomTGCheapRate") + "%s", PAD, Misc.getHighlightColor(), CHEAP_PROB); // "• Cheap Hullmod Rate: "
            tooltip.addPara(getString("randomTGStandardRate") + "%s", PAD, Misc.getHighlightColor(), STANDARD_PROB); // "• Standard Hullmod Rate: "
        }
        tooltip.addPara(descriptionText, PAD);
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

    // the {Remove S-Mod} placeholders are hidden, and the confirmation screen can't handle hidden hullmods, so unhide them for a bit
    public static void unhideHullMod(HullModSpecAPI hullModSpec) {
        if (hullModSpec.isHidden()) {
            hullModSpec.setHidden(false);
            hullModSpec.addTag(SHOULD_BE_HIDDEN);
        }
        if (hullModSpec.isHiddenEverywhere()) {
            hullModSpec.setHiddenEverywhere(false);
            hullModSpec.addTag(SHOULD_BE_HIDDEN_EVERYWHERE);
        }
    }

    // randomizes OP cost so that you can't predict the hullmod based on xp gain
    // adds a tag so that we can remember the original cost
    private static void randomizeOPCost(HullModSpecAPI hullModSpec, ShipAPI.HullSize hullSize, Random random) {
        // random number between 2 (ATG/Expanded Mags) to 10 (ECM/Nav Relay for FFs)
        // if you get Command Center or SO, lucky you!
        int newOPCost = (RANDOM_COST_MIN + random.nextInt(RANDOM_COST_MAX + 1 - RANDOM_COST_MIN));
        //log.info(newOPCost);
        switch (hullSize) {
            case FRIGATE:
                hullModSpec.addTag(MOD_ID + "_" + FRIGATE_CODE + "_" + hullModSpec.getFrigateCost());
                hullModSpec.setFrigateCost(newOPCost);
                break;
            case DESTROYER:
                hullModSpec.addTag(MOD_ID + "_" + DESTROYER_CODE + "_" + hullModSpec.getDestroyerCost());
                hullModSpec.setDestroyerCost(2 * newOPCost);
                break;
            case CRUISER:
                hullModSpec.addTag(MOD_ID + "_" + CRUISER_CODE + "_" + hullModSpec.getCruiserCost());
                hullModSpec.setCruiserCost(3 * newOPCost);
                break;
            case CAPITAL_SHIP:
                hullModSpec.addTag(MOD_ID + "_" + CAPITAL_SHIP_CODE + "_" + hullModSpec.getCapitalCost());
                hullModSpec.setCapitalCost(5 * newOPCost);
                break;
            case DEFAULT:
                log.error("Something broke: adjusting OP Cost for hull size " + hullSize);
                break; // do nothing
        }
    }

    // fix all the stuff we broke in the previous methods
    public static void restoreHullMod(HullModSpecAPI hullModSpec) {
        // fix Hidden
        if (hullModSpec.hasTag(SHOULD_BE_HIDDEN)) {
            hullModSpec.setHidden(true);
            hullModSpec.getTags().remove(SHOULD_BE_HIDDEN);
        }
        // fix HiddenEverywhere
        if (hullModSpec.hasTag(SHOULD_BE_HIDDEN_EVERYWHERE)) {
            hullModSpec.setHiddenEverywhere(true);
            hullModSpec.getTags().remove(SHOULD_BE_HIDDEN_EVERYWHERE);
        }
        // fix OP costs
        String opCostTag = null;
        for (String tag : hullModSpec.getTags()) {
            //(tag + ": " + tag.matches(OP_COST_REGEX));
            if (tag.matches(OP_COST_REGEX)) {
                opCostTag = tag;
                String hullSize = tag.split("_")[1];
                int opCost = Integer.parseInt(tag.split("_")[2]);
                switch (hullSize) {
                    case FRIGATE_CODE:
                        hullModSpec.setFrigateCost(opCost);
                        break;
                    case DESTROYER_CODE:
                        hullModSpec.setDestroyerCost(opCost);
                        break;
                    case CRUISER_CODE:
                        hullModSpec.setCruiserCost(opCost);
                        break;
                    case CAPITAL_SHIP_CODE:
                        hullModSpec.setCapitalCost(opCost);
                        break;
                    default:
                        log.error("Something broke: Restoring OP cost for hull size " + hullSize);
                        break; // do nothing
                }
                break;
            }
        }
        if (opCostTag != null) {
            hullModSpec.getTags().remove(opCostTag);
        }
    }

    public static void restoreHullMod(String hullModId) {
        restoreHullMod(Global.getSettings().getHullModSpec(hullModId));
    }

    // method used to check for incompatibilities
    // look at this poggers ternary operator
    public static String getOtherModsInCategory(ShipAPI ship, String currMod, String category) {
        String otherMods = null;
        for (String id : ship.getVariant().getHullMods()) {
            HullModSpecAPI mod = Global.getSettings().getHullModSpec(id);
            if (!mod.hasTag(category) || id.equals(currMod)) continue;
            otherMods = otherMods == null ? mod.getDisplayName() : otherMods + ", " + mod.getDisplayName();
        }
        return otherMods;
    }

    public static WeightedRandomPicker<String> populatePicker(String mode, Random random, ShipAPI ship) {
        ShipAPI.HullSize hullSize = ship.getHullSize();
        ArrayList<String> validHullModIds = getValidHullMods(ship);
        WeightedRandomPicker<String> picker = (random != null) ? new WeightedRandomPicker<String>(random) : new WeightedRandomPicker<String>();
        switch (mode) {
            case PROPORTIONAL_CODE:
                // PROPORTIONAL
                // Assigns weight of 1/OP, 1/(20*size) if 0 cost
                int INCR_FOR_FREE_MODS = Math.max(1, PR_INCR_FOR_FREE_MODS);
                for (String hullModId : validHullModIds) {
                    int opCost = Global.getSettings().getHullModSpec(hullModId).getCostFor(hullSize);
                    if (opCost < 1) {
                        opCost = INCR_FOR_FREE_MODS * getSizeMult(hullSize);
                    }
                    picker.add(hullModId, 1.0f / opCost);
                }
                break;
            case TRUE_GACHA_CODE:
                // TRUE GACHA
                // Assigns weight according to class: cheap (<=3*size OP) (62.5%), standard (37.5%)
                ArrayList<String> cheap = new ArrayList<>(), standard = new ArrayList<>();
                for (String hullModId : validHullModIds) {
                    int opCost = Global.getSettings().getHullModSpec(hullModId).getCostFor(hullSize);
                    if (opCost <= TG_COST_FOR_CHEAP * getSizeMult(hullSize)) {
                        cheap.add(hullModId);
                    } else {
                        standard.add(hullModId);
                    }
                }
                for (String hullModId : cheap) {
                    picker.add(hullModId, TG_CHEAP_MULT / cheap.size());
                }
                for (String hullModId : standard) {
                    picker.add(hullModId, TG_STANDARD_MULT / standard.size());
                }
                break;
            default: // case "CL"
                for (String hullModId : validHullModIds) {
                    picker.add(hullModId, 1f);
                }
        }
        return picker;
    }

    private static int getSizeMult(ShipAPI.HullSize hullSize) {
        switch (hullSize) {
            case DESTROYER:
                return 2;
            case CRUISER:
                return 3;
            case CAPITAL_SHIP:
                return 5;
            default:
                return 1;
        }
    }

    // only the hullmods the game itself would let you s-mod onto this ship
    public static ArrayList<String> getValidHullMods(ShipAPI ship) {
        ShipVariantAPI variant = ship.getVariant();
        // playerFaction.getKnownHullMods() NPEs if done outside campaign
        boolean onlyKnown = ONLY_KNOWN_HULLMODS && Global.getCurrentState() == GameState.CAMPAIGN;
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
                    || (onlyKnown && !Global.getSector().getPlayerFaction().knowsHullMod(hullModId))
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
