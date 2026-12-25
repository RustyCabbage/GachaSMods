# Claude instructions: Gacha S-Mods

A Starsector mod in Java, about 500 lines. `README.md` describes it for players. Pending and past changes: `docs/change-log.md`.

## Where things are
- `src/data/hullmods/`: the Random S-Mod hullmod.
- `src/data/scripts/`: settings loading, replacing s-mods when the player confirms (`GachaSMods_RefitListener`), picking and trying out random ones (`GachaSMods_Roller`), redrawing the refit screen through reflection (`GachaSMods_RefitScreen`), shared helpers.
- `data/`: the game's config, hullmod table and text. `jars/GachaSMods.jar` is the built mod and is tracked.

## `main` is live for players
Installed copies of the mod read these files straight from `main`, so a merge reaches players at once, before any release:
- `gsmods.version` (update checks)
- `data/config/settings.json` (blacklist)
- `data/config/greylistedHullmods.json` (unused since 1.6.0; released versions still fetch it)
- `src/data/GachaSMods_customWeights.json` (unused since 1.6.0; released versions still fetch it)

A PR that changes any of them stays a draft until the owner approves it. Keep them readable by the last released version of the mod.

## Rules
- Check every game API call, constant and behaviour against the game's own files or the Starsector knowledge skill, never from memory. The owner's installed game decides when they disagree.
- Compile and test in game on the owner's computer. The game's jars, logs and screenshots never go in this repo. GitHub cannot compile the mod.
- Test in a separate mods and saves folder, never the owner's own.
- A change to mod behaviour needs an in-game check before it is called done. Say what was seen and what was not tested.
- Run `python scripts/check.py` before every push. Add one line under "Unreleased" in `docs/change-log.md`.
- Before merging a code change, run the review in `docs/REVIEW.md`: a fresh agent on Opus 5.6 at low effort that did not do the work. Fix what it finds or say in the PR why not. Small text changes skip it.
- Nothing personal in files, branch names, commits or PRs: no names of people or computers, emails, paths outside the repo, Claude session or project links, or "Requested by" lines. The account name `RustyCabbage` is fine. Commits use the account's no-reply address. Cloud threads don't load `.claude/settings.json`, so there run `export TZ=UTC` before committing and leave out the session link yourself, even where a default asks for it.
- One branch and one PR per feature. Merge `main` into the branch before each push. Open the PR as a draft and mark it ready when done.
- Go ahead without asking: edits, checks, fixing review findings, opening and merging your own PR once checks and review pass.
- Ask first: releases, forum posts, and changes to the four live files above.
- Models: Sonnet 5.6 for clearly specified work, Opus 5.6 for design and hard bugs, Fable only when the owner asks.
- Finish every item of the plan. Don't stop at a list of ideas.

## Release
The owner approves each one. `mod_info.json`, `gsmods.version` and its download link must carry the same version, which the check command enforces when `gsmods.version` changes. The zip holds only `data/`, `graphics/` if present, `jars/`, `src/`, `gsmods.version`, `mod_info.json` and `README.md`. Publish the release before `gsmods.version` changes on `main`, so the download link works when players are told about it.
