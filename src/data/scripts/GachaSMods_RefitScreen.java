package data.scripts;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignUIAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import org.apache.log4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

/**
 * Makes the refit screen show s-mods that were changed after it saved the ship. The API has no way to do that, so this
 * calls the refit screen's own redraw function by name. If a game update changes it, the screen just isn't redrawn.
 */
public class GachaSMods_RefitScreen {

    private static final Logger log = Global.getLogger(GachaSMods_RefitScreen.class);

    static void redraw() {
        try {
            CampaignUIAPI ui = Global.getSector().getCampaignUI();
            Object dialog = ui.getCurrentInteractionDialog(); // open when docked, and then it has its own refit screen
            Object core = dialog == null ? call(ui, "getCore") : call(dialog, "getCoreUI");
            if (!redraw(call(core, "getCurrentTab"))) {
                log.warn("Could not find the refit screen to redraw it");
            }
        } catch (Throwable t) {
            log.warn("Could not redraw the refit screen", t);
        }
    }

    // looks through the component and everything inside it
    private static boolean redraw(Object component) throws Throwable {
        if (!(component instanceof UIPanelAPI)) {
            return false;
        }
        if (getMethod(component, "syncWithCurrentVariant") != null) {
            call(component, "syncWithCurrentVariant");
            return true;
        }
        for (Object child : (List<?>) call(component, "getChildrenCopy")) {
            if (redraw(child)) {
                return true;
            }
        }
        return false;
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
