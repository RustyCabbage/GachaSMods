# Change log

One line per change, newest first. A release moves the lines under "Unreleased" to its version. Versions up to 1.5.2 are described in the GitHub releases.

## Unreleased
- 1.6.0 lets computer fleets and derelicts have s-mods again: every hullmod was marked as one that can't be built in for the whole campaign, and the game skips those when it gives ships s-mods. They are now only marked while the refit screen is open.
- 1.6.0 also rolls when another mod's own window builds in {Random S-Mod}, instead of sometimes leaving it on the ship.
- 1.6.0 takes its hullmods off ships more thoroughly on save and load: also the hidden one that 1.5.2 left built in, which crashed the game when such a ship was stripped, and {Random S-Mod} on ships stored at abandoned stations, which stopped the save from loading once the mod was removed; a ship, fleet or market that can't be read is skipped instead of stopping the game. Not fixed: a 1.5.2 save with {Remove S-Mod} still installed on a ship at an abandoned station doesn't load.
- 1.6.0 is for 0.98.5a-RC10, which no longer lets hullmods that can't be built in be picked when changing s-mods for credits: pick {Random S-Mod} there, like when building in. Removed the setting for random swaps, since the game now blocks every other pick.
- 1.6.0 no longer crashes when a mission's refit screen lists hullmods; {Random S-Mod} is left out there, since it only works in the campaign.
- 1.6.0 redraws the refit screen after a roll, so it shows the new s-mod right away.
- 1.6.0 rolls the s-mod only when you confirm, so nothing shows beforehand; covers modules that can be refitted; tries each hullmod on a copy of the ship first and skips ones that break; skips unlearned hullmods that can't be found as loot.
- 1.6.0 cut down to its core: removed {Remove S-Mod}, the greylist, the Proportional and True Gacha modes (every hullmod is now equally likely), the random bonus XP, and all settings except the blacklist.
- 1.6.0 for 0.98.5a, a Lite version: changing s-mods for credits rolls a random s-mod; only hullmods the game lets you s-mod can be rolled; removed the online blacklist, custom weights, True Random mode and hidden or d-mod rolls.
- Project setup for Claude: instructions, shared settings, review checklist and a check command. No change to the mod.

## After 1.5.2, on `main` but never released
- Marked for 0.96a-RC10 (1.5.2 was for 0.95.1a-RC3) and rebuilt the jar.
- Fixed the online blacklist, followed a hullmod rename in the special upgrades mod, and updated the settings, greylist and custom weights (February to June 2023).
