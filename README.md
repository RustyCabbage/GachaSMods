# Gacha S Mods
 
Fixes all design issues with s-modding, 92% guaranteed. Ü

## What it does
- Adds {Random S-Mod}, a free hullmod. Build it in and the ship gets a random hullmod as an s-mod instead.
- Blocks building in any other hullmod. So if you want s-mods, they have to be randomized.
- Changing s-mods for credits at your own colony with heavy industry gives a random s-mod too, whatever you pick there. This works for ship modules too, if the ship lets you refit them.
- Nothing is rolled until you confirm. A message then tells you what you got. The refit screen may keep showing {Random S-Mod} until you change something or select the ship again.
- Only rolls hullmods the game would normally let you s-mod onto that ship, whether or not you have learned them. Each one is equally likely. Hullmods that use up a special item are left out, and so are ones you haven't learned that can never be found as loot.
- Tries each rolled hullmod on a hidden copy of the ship first, and rolls another if it breaks. This can't catch a hullmod from another mod that only causes problems later, in combat or on the campaign map; add those to the blacklist.
- No save scumming: a ship rolls the same s-mods every time until you've confirmed, even after reloading.
- Expect a mild amount of jank as required to workaround various UI limitations. I did my best, I swear.

## Options (data/config/settings.json)
- Randomize S-Mod Swaps: turn it off to get the hullmod you picked when changing s-mods for credits.
- Blacklisted Hullmods: want to not roll specific hullmods? Add their hullmod IDs here.
