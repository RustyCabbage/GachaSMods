package data.hullmods;

import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseHullMod;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.util.Misc;
import data.scripts.GachaSMods_RefitListener;

import java.awt.*;

// does nothing by itself. GachaSMods_RefitListener replaces it with a random s-mod once building it in is confirmed
public class GachaSMods_randomSMod extends BaseHullMod {

    // called for the ship or module being edited when a hullmod dialog opens, and after every click in it
    @Override
    public boolean showInRefitScreenModPickerFor(ShipAPI ship) {
        if (Global.getCurrentState() != GameState.CAMPAIGN) {
            return false; // missions have a refit screen too, but no player fleet, story points or saved rolls
        }
        GachaSMods_RefitListener.setEdited(ship);
        return true;
    }

    @Override
    public Color getNameColor() {
        return Misc.getHighlightColor();
    }
}
