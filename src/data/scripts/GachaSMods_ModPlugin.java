package data.scripts;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.SubmarketAPI;
import com.fs.starfarer.api.combat.ShipVariantAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.loading.HullModSpecAPI;
import org.apache.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;

import static data.scripts.GachaSMods_Utils.*;

public class GachaSMods_ModPlugin extends BaseModPlugin {

    // settings in data/config/settings.json
    public static final String
            SETTINGS_JSON = "data/config/settings.json",
            RANDOMIZE_SMOD_SWAPS_SETTING = MOD_ID + "_" + "randomizeSModSwaps",
            BLACKLISTED_HULLMODS_ARRAY = MOD_ID + "_" + "blacklistedHullmods",
            ORIGINAL_NO_BUILD_IN = MOD_ID + "_" + "originalNoBuildIn"; // tag for hullmods that can't be built in even without this mod

    public static boolean RANDOMIZE_SMOD_SWAPS = true;

    private final Logger log = Global.getLogger(GachaSMods_ModPlugin.class);

    @Override
    public void onApplicationLoad() {
        loadSettings();
        for (HullModSpecAPI hullModSpec : Global.getSettings().getAllHullModSpecs()) {
            if (hullModSpec.hasTag(Tags.HULLMOD_NO_BUILD_IN)) {
                hullModSpec.addTag(ORIGINAL_NO_BUILD_IN);
            }
        }
    }

    @Override
    public void onGameLoad(boolean newGame) {
        loadSettings();
        // block building-in all the other hullmods
        for (HullModSpecAPI hullModSpec : Global.getSettings().getAllHullModSpecs()) {
            if (!hullModSpec.getId().startsWith(MOD_ID)) {
                hullModSpec.addTag(Tags.HULLMOD_NO_BUILD_IN);
            }
        }
        // remove hullmods from being known by other factions for save compatibility
        // note that having them be a default hullmod in the .csv avoids it being added to loot tables, I think
        for (FactionAPI faction : Global.getSector().getAllFactions()) {
            if (faction.getId().equals(Factions.PLAYER)) {
                continue;
            }
            Iterator<String> knownHullMods = faction.getKnownHullMods().iterator();
            while (knownHullMods.hasNext()) {
                String hullModId = knownHullMods.next();
                if (hullModId.startsWith(MOD_ID)) {
                    knownHullMods.remove();
                }
            }
        }
        // older versions could leave hullmods in the save that no longer exist
        removeModHullModsFromShips();
        // transient, so it never ends up in the save
        Global.getSector().getListenerManager().addListener(new GachaSMods_RefitListener(), true);
        // should these hullmods require a spaceport? there is no Tags.REQUIRES_SPACEPORT, so I am too lazy
    }

    // for save compatibility
    @Override
    public void beforeGameSave() {
        FactionAPI faction = Global.getSector().getPlayerFaction();
        Iterator<String> knownHullMods = faction.getKnownHullMods().iterator();
        while (knownHullMods.hasNext()) {
            String hullModId = knownHullMods.next();
            if (hullModId.startsWith(MOD_ID)) {
                knownHullMods.remove();
            }
        }
        removeModHullModsFromShips();
    }

    private void removeModHullModsFromShips() {
        long tick = System.currentTimeMillis();
        // check for ships in storage / sold to markets
        for (MarketAPI market : Global.getSector().getEconomy().getMarketsCopy()) {
            for (SubmarketAPI submarket : market.getSubmarketsCopy()) {
                if (submarket.getCargo().getMothballedShips() == null) {
                    continue;
                }
                for (FleetMemberAPI m : submarket.getCargo().getMothballedShips().getMembersListCopy()) {
                    removeModHullMods(m.getVariant());
                }
            }
        }
        // frick what if the Cabal steals one or something
        for (LocationAPI loc : Global.getSector().getAllLocations()) {
            for (CampaignFleetAPI f : loc.getFleets()) {
                for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
                    removeModHullMods(m.getVariant());
                }
            }
        }
        long tock = System.currentTimeMillis();
        log.info("Time to clean ships of hullmods (ms): " + (tock - tick)); //in my test this took 1 ms
    }

    private static void removeModHullMods(ShipVariantAPI variant) {
        for (String hullModId : new ArrayList<>(variant.getSMods())) {
            if (hullModId.startsWith(MOD_ID)) {
                variant.removePermaMod(hullModId);
            }
        }
        variant.getHullMods().removeIf(hullModId -> hullModId.startsWith(MOD_ID));
        if (variant.getStationModules() == null) {
            return;
        }
        for (String slotId : variant.getStationModules().keySet()) {
            ShipVariantAPI module = variant.getModuleVariant(slotId);
            if (module != null && !module.isStockVariant()) { // stock variants are shared by all ships and can't be edited
                removeModHullMods(module);
            }
        }
    }

    private void loadSettings() {
        try {
            JSONObject settings = Global.getSettings().getMergedJSONForMod(SETTINGS_JSON, MOD_ID);
            RANDOMIZE_SMOD_SWAPS = settings.optBoolean(RANDOMIZE_SMOD_SWAPS_SETTING, true);
            JSONArray array = settings.getJSONArray(BLACKLISTED_HULLMODS_ARRAY);
            for (int i = 0; i < array.length(); i++) {
                BLACKLISTED_HULLMODS.add(array.getString(i));
            }
            log.info("Randomize s-mod swaps: " + RANDOMIZE_SMOD_SWAPS + ", blacklisted hullmods: " + BLACKLISTED_HULLMODS);
        } catch (IOException | JSONException e) {
            log.error("Could not load " + MOD_ID + "/" + SETTINGS_JSON, e);
        }
    }
}
