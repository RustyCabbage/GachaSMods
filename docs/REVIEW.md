# Review before merge

For one read-only agent that did not do the work. Give it the diff in a file, this page and `CLAUDE.md`, and not your own conclusion.

Check, in this order:
1. **Crashes:** null ships, variants, markets or specs; hullmod ids that no longer exist; hullmods from other mods.
2. **Shared state:** a hullmod's cost, tags or hidden flag is changed for the whole game session. Every path, including cancel, closing the screen and reload, must put it back.
3. **Confirming and cancelling:** story points, credits and bonus XP are right for each, and the no-save-scumming setting still holds.
4. **Game API:** every call exists in the target game version, with the evidence named.
5. **Saves:** a save made with the previous version still loads.
6. **Settings:** each option still does what its comment in `data/config/settings.json` says.
7. **Live files:** any change to the four files listed in `CLAUDE.md` is named, approved, and readable by the released mod.
8. **Claims:** anything the PR says was tested has evidence.

Report at most 15 findings, worst first, one per line: `file:line | what is wrong | evidence`. Say so when there are none. The PR records the number of findings and what was done about each.
