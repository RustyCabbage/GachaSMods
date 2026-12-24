package data.scripts;

import java.util.HashSet;
import java.util.Set;

public class GachaSMods_Utils {

    // just gonna save any variables I use multiple times in here, whatever
    public static final String MOD_ID = "GachaSMods";
    // keys saved to sector.getPersistentData()
    public static final String
            SAVED_SEED = MOD_ID + "_" + "SAVED SEED",
            SHOULD_LOAD_SEED = MOD_ID + "_" + "SHOULD_LOAD_SEED",
            TEMP_SEED = MOD_ID + "_" + "TEMP_SEED";
    // hullmod ids
    public static final String RANDOM_SMOD_ID = MOD_ID + "_" + "randomSMod";
    public static final Set<String> BLACKLISTED_HULLMODS = new HashSet<>(); // blacklisted hullmods
}
