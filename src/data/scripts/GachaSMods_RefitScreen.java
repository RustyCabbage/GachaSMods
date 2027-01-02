package data.scripts;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import org.apache.log4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

/**
 * Redraws the refit screen and finds the ship in it, which the API doesn't cover, by calling the game's methods by name.
 * If a game update changes them, the screen isn't redrawn after a roll, and {Random S-Mod} isn't replaced when another
 * mod's own window builds it in, but nothing breaks.
 */
public class GachaSMods_RefitScreen {

    private static final Logger log = Global.getLogger(GachaSMods_RefitScreen.class);

    // makes the refit screen show s-mods that were changed after it saved the ship
    static void redraw() {
        try {
            Object screen = getScreen();
            if (screen == null) {
                log.warn("Could not find the refit screen to redraw it");
            } else {
                call(screen, "syncWithCurrentVariant");
            }
        } catch (Throwable t) {
            log.warn("Could not redraw the refit screen", t);
        }
    }

    // the ship or module the refit screen shows, or null if that can't be found out
    static ShipAPI getShip() {
        try {
            Object screen = getScreen();
            return screen == null ? null : (ShipAPI) call(call(screen, "getShipDisplay"), "getShip");
        } catch (Throwable t) {
            log.warn("Could not get the ship from the refit screen", t);
            return null;
        }
    }

    private static Object getScreen() throws Throwable {
        return find(call(getCore(), "getCurrentTab"), "syncWithCurrentVariant");
    }

    private static Object getCore() throws Throwable {
        CampaignUIAPI ui = Global.getSector().getCampaignUI();
        Object dialog = ui.getCurrentInteractionDialog(); // open when docked, and then it has its own refit screen
        return dialog == null ? call(ui, "getCore") : call(dialog, "getCoreUI");
    }

    // the component itself or the first one inside it that has this method, or null
    private static Object find(Object component, String method) throws Throwable {
        if (!(component instanceof UIPanelAPI)) {
            return null;
        }
        if (getMethod(component, method) != null) {
            return component;
        }
        for (Object child : (List<?>) call(component, "getChildrenCopy")) {
            Object found = find(child, method);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Object call(Object object, String name) throws Throwable {
        MethodHandle invoke = MethodHandles.lookup().findVirtual(getMethodClass(), "invoke",
                MethodType.methodType(Object.class, Object.class, Object[].class));
        return invoke.invoke(getMethod(object, name), object, new Object[0]);
    }

    // the public method with this name and no parameters, or null
    private static Object getMethod(Object object, String name) throws Throwable {
        MethodHandle getMethod = MethodHandles.lookup().findVirtual(Class.class, "getMethod",
                MethodType.methodType(getMethodClass(), String.class, Class[].class));
        try {
            return getMethod.invoke(object.getClass(), name, new Class<?>[0]);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    // the game doesn't let mods use this class by name
    private static Class<?> getMethodClass() throws ClassNotFoundException {
        return Class.forName("java.lang.reflect.Method", false, Class.class.getClassLoader());
    }
}
