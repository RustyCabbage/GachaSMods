package data.scripts;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CoreUITabId;
import com.fs.starfarer.api.campaign.listeners.CoreUITabListener;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.loading.HullModSpecAPI;

import java.util.HashSet;
import java.util.Set;

import static data.scripts.GachaSMods_Utils.*;

/**
 * Keeps the player from building in any hullmod other than {Random S-Mod}, by marking them as ones that can't be built
 * in. Only while the refit screen is open: the game also checks that mark when it gives s-mods to the ships of other
 * fleets and to derelicts, and so do other mods.
 */
public class GachaSMods_BuildInBlocker implements CoreUITabListener, EveryFrameScript {

    // the hullmods marked here, so that marks from the game and from other mods stay. kept over loading another save
    private static final Set<String> marked = new HashSet<>();

    public GachaSMods_BuildInBlocker() {
        unblock(); // the refit screen may have been open in another save
    }

    static void block() {
        if (!marked.isEmpty()) {
            return;
        }
        for (HullModSpecAPI spec : Global.getSettings().getAllHullModSpecs()) {
            if (!spec.getId().startsWith(MOD_ID) && !spec.hasTag(Tags.HULLMOD_NO_BUILD_IN)) {
                spec.addTag(Tags.HULLMOD_NO_BUILD_IN);
                marked.add(spec.getId());
            }
        }
    }

    private static void unblock() {
        for (String id : marked) {
            Global.getSettings().getHullModSpec(id).getTags().remove(Tags.HULLMOD_NO_BUILD_IN);
        }
        marked.clear();
    }

    @Override
    public void reportAboutToOpenCoreTab(CoreUITabId tab, Object param) {
        if (tab == CoreUITabId.REFIT) {
            block();
        }
    }

    @Override
    public void advance(float amount) {
        if (!marked.isEmpty() && Global.getSector().getCampaignUI().getCurrentCoreTab() != CoreUITabId.REFIT) {
            unblock();
        }
    }

    @Override
    public boolean isDone() {
        return false;
    }

    @Override
    public boolean runWhilePaused() {
        return true;
    }
}
