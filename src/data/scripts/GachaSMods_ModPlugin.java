package data.scripts;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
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
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import static data.scripts.GachaSMods_Utils.*;

public class GachaSMods_ModPlugin extends BaseModPlugin {

    // settings in data/config/settings.json
    public static final String
            SETTINGS_JSON = "data/config/settings.json",
            BLACKLISTED_HULLMODS_ARRAY = MOD_ID + "_" + "blacklistedHullmods",
            ORIGINAL_NO_BUILD_IN = MOD_ID + "_" + "originalNoBuildIn"; // tag for hullmods that can't be built in even without this mod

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
        int skipped = 0;
        // check for ships in storage / sold to markets. abandoned stations and the like aren't part of the economy, so
        // their markets are only found through the things they belong to. planets are left out: asking an uninhabited
        // planet for its market makes the game swap its lightweight one for a full one, and colonies are in the economy
        Set<MarketAPI> markets = Collections.newSetFromMap(new IdentityHashMap<>());
        markets.addAll(Global.getSector().getEconomy().getMarketsCopy());
        for (LocationAPI loc : Global.getSector().getAllLocations()) {
            for (SectorEntityToken entity : loc.getAllEntities()) {
                if (!(entity instanceof PlanetAPI) && entity.getMarket() != null) {
                    markets.add(entity.getMarket());
                }
            }
        }
        for (MarketAPI market : markets) {
            for (FleetMemberAPI m : getStoredShips(market)) {
                skipped += removeModHullMods(m, skipped == 0);
            }
        }
        // frick what if the Cabal steals one or something
        for (LocationAPI loc : Global.getSector().getAllLocations()) {
            for (CampaignFleetAPI f : loc.getFleets()) {
                for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
                    skipped += removeModHullMods(m, skipped == 0);
                }
            }
        }
        if (skipped > 0) {
            log.warn("Could not clean the hullmods of " + skipped + " ships");
        }
        long tock = System.currentTimeMillis();
        log.info("Time to clean ships of hullmods (ms): " + (tock - tick)); //in my test this took 1 ms
    }

    private List<FleetMemberAPI> getStoredShips(MarketAPI market) {
        List<FleetMemberAPI> ships = new ArrayList<>();
        try {
            for (SubmarketAPI submarket : market.getSubmarketsCopy()) {
                // getCargo() would create a cargo for every submarket that never had one
                CargoAPI cargo = submarket.getCargoNullOk();
                if (cargo != null && cargo.getMothballedShips() != null) {
                    ships.addAll(cargo.getMothballedShips().getMembersListCopy());
                }
            }
        } catch (Throwable t) { // a market from another mod may not work like the game's own
            log.warn("Could not look for stored ships in a market", t);
        }
        return ships;
    }

    // this runs on every save and load, where an error would stop the game. so a ship that can't be cleaned is skipped.
    // returns how many were skipped, 0 or 1
    private int removeModHullMods(FleetMemberAPI member, boolean logError) {
        try {
            if (member.getVariant() != null) {
                removeModHullMods(member.getVariant());
            }
            return 0;
        } catch (Throwable t) { // e.g. a ship from another mod whose modules can't be looked up
            if (logError) {
                log.warn("Could not clean the hullmods of a ship", t);
            }
            return 1;
        }
    }

    private static void removeModHullMods(ShipVariantAPI variant) {
        // built-in hullmods that aren't s-mods count too: 1.5.2 left GachaSMods_hiddenHullModFix on ships that way. the
        // game puts every built-in hullmod back on the ship when it is stripped, and stops on one that no longer exists
        List<String> builtIn = new ArrayList<>(variant.getPermaMods());
        builtIn.addAll(variant.getSMods());
        for (String hullModId : builtIn) {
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
            JSONArray array = settings.getJSONArray(BLACKLISTED_HULLMODS_ARRAY);
            for (int i = 0; i < array.length(); i++) {
                BLACKLISTED_HULLMODS.add(array.getString(i));
            }
            log.info("Blacklisted hullmods: " + BLACKLISTED_HULLMODS);
        } catch (IOException | JSONException e) {
            log.error("Could not load " + MOD_ID + "/" + SETTINGS_JSON, e);
        }
    }
}
