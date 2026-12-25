# mc-plugin-reputation

> [!WARNING]
> **AI-generated content.** This repository is comprised of AI-generated content, including its code,
> tests, documentation and configuration. Review it yourself before relying on it.

A Paper plugin that tracks per-category reputation between players, and
between players and settlements. The settlements themselves are kept by
WorldCore, which is required.

## Features

- **Settlements**: the villages WorldCore found, and the settlements other
  plugins gave it. WorldCore's settlements around other structures, such as
  shipwrecks, temples and outposts, have no standing: looting them is not theft,
  and visiting or defending them earns nothing.
- **Categories** defined in `config.yml`.
- **Scores** per player, toward each settlement and each other player.
- **Event capture**, each part separately configurable under `event-capture`:

  | What happens | Effect |
  |---|---|
  | Hitting or killing a player (also with TNT, crystals, beds, respawn anchors, lightning, or a pet), unless they attacked first or are Wanted | hostility toward them, and toward the settlement it happens in |
  | Killing a monster in a settlement (up to a daily limit) | protection toward the settlement, and works off hostility |
  | Breaking a container in a settlement, taking items from one, or putting a hopper under one | hostility up and trust down with the settlement; hostility toward the player who owns it, if any |
  | Hurting or killing a villager of a settlement, or killing its iron golem | hostility up and trust down with the settlement |
  | Tearing down the buildings of a discovered village, by hand or with an explosion | hostility up and trust down with the village, for every 5 blocks |
  | Trading with a villager of a settlement (up to a daily limit) | commerce and trust with the settlement |
  | Entering a settlement for the first time ever | exploration with the settlement |
  | Killing a hostile mob that just hurt another player | protection and trust toward them |

- **History**: an append-only record of every score change except decay.
- **Decay** toward zero at a daily rate per category, and a lockout on regaining
  a category after repeated severe offenses.
- **Standing**: scores with a settlement add up to one of five tiers, announced
  on entry and whenever it changes.

  | Tier | Effect |
  |---|---|
  | Outlaw | villagers refuse to trade, iron golems attack on sight |
  | Distrusted | higher prices |
  | Neutral | none |
  | Trusted | lower prices |
  | Honored | lowest prices |

- **Redemption**: fines, donations, and defending the settlement work off
  hostility.
- **Amends**: undoing the damage within a day gives back part of what an offense
  cost: returning stolen items, replacing a destroyed container, building a new
  iron golem, or curing a zombie villager after killing a villager.
  `/reputation me` lists what you can still do.
- **Wanted**: a player who keeps attacking or robbing others can be attacked by anyone
  without consequences, and victims can put a bounty on them. It ends with time
  or forgiveness; a bounty keeps it going until collected or cancelled.
- **Events** for other plugins in `dev.example.reputation.api`:
  `ReputationChangeEvent` and `StandingTierChangeEvent`.
- **API** for other plugins to look up and change reputation:
  `ReputationApi` in the same package. See [below](#for-other-plugins).

Not implemented: a history GUI, and settlement alliances, rivalries, and
factions.

## Install

1. Build or download `Reputation-<version>-<paper target>.jar`.
2. Put it in `plugins/`, next to WorldCore, and start the server.
3. Edit `plugins/Reputation/config.yml` to rename categories or add your own;
   every option is documented there. Invalid YAML, values of the wrong type and
   unknown blocks or items are errors: the plugin does not start, or a reload keeps the previous
   configuration. Unknown options are only warned about.

## Commands and permissions

- `/reputation me`: your standing with each settlement, what it does, and how
  to improve it, and the bounties you have placed. Requires `reputation.view`
  (default: everyone).
- `/reputation show <player>`: a player's standing and scores with each
  settlement, and whether they are Wanted. Requires `reputation.view`.
- `/reputation top [settlement]`: the ten players a settlement thinks best of.
  Without a settlement, the one you are in. Requires `reputation.view`.
- `/reputation fine [settlement] [points]`: pay emeralds to work off hostility.
  Requires `reputation.redeem` (default: everyone).
- `/reputation donate`: give the held items to the settlement you are in.
  Requires `reputation.redeem`.
- `/reputation wanted`: list Wanted players and their bounties. Requires
  `reputation.view`.
- `/reputation bounty <player> <amount> [emeralds|money]`, `bounty cancel
  <player>`: put emeralds (the default) or money on a Wanted player who attacked
  you, or take them back. Whoever kills the player gets both, unless they have
  left the server by then; the bounty then stays. Money comes in whole units and
  needs VaultUnlocked and an economy plugin, also one that supports only the older
  Vault API, such as EssentialsX. If the economy can't pay, the money stays on the
  player. Requires `reputation.bounty` (default: everyone).
- `/reputation forgive <player>`: clear a player's hostility toward you.
  Requires `reputation.bounty`.
- `/reputation get <player> <player|settlement> <target> <category>`: look up
  a score. Requires `reputation.view` (default: everyone).
- `/reputation history <player|settlement> <target> [actor] [limit]`: recent
  score changes. Requires `reputation.view`.
- `/reputation set <player> <player|settlement> <target> <category> <value>`:
  set a score.
- `/reputation container settlement|<player>`: set who owns the container you
  are looking at.
- `/reputation reload`: reload `config.yml`.

`set`, `container`, and `reload` require `reputation.admin` (default: op).

Commands take a settlement by name, with an underscore for each space
(`Old_Camp`). When several share a name, the command lists their ids to use
instead. To rename, delete, or list settlements, use WorldCore's
`/wc settlement`.

Nothing done in creative or spectator mode counts, nor by players with
`reputation.bypass` (default: nobody). Fines, donations, and bounties can't be
paid in creative mode.

## WorldCore

WorldCore is required: without it the server refuses to load Reputation, and if
WorldCore fails to start Reputation disables itself. Reputation looks settlements
up in WorldCore and keeps none of its own, so a new or renamed
settlement counts at once. Which structures become settlements is set in
WorldCore's `config.yml`; those with "village" in their key count here. Scores are stored under a settlement's WorldCore id:
renaming it keeps them, and deleting it leaves them unused.

Players see these:

- Entering a settlement shows WorldCore's entry message, which names the
  settlement and, when Reputation has one, the player's standing in it
  (for example "Trusted"). Players who turned off WorldCore's notices don't see
  it.
- The score summary appears on WorldCore's shared action bar, with the other
  plugins' lines, rather than replacing them.
- WorldCore's history for a settlement records two kinds of event, shown
  there with the rest of its history:
  - `standing_changed`: "<player>: <old> to <new>", when the player's standing
    in that settlement changes. Recorded only for players who are online.
  - `wanted`: "<player> is now Wanted for crimes against other players.", recorded
    on the settlement at the player's location, or on the base region there,
    when the player becomes Wanted. Nothing is recorded when they are offline.

Startup, reload, and clearing Wanted status record nothing.

## Player claims

Settlements that WorldCore calls player claims have no standings, whichever plugin
made them: visiting, trading or taking things there changes nothing. Attacking a
player there still raises the attacker's hostility toward that player, as it does
anywhere.

## Lawless places

In a place with the WorldCore region tag `reputation:lawless`, such as an arena,
fighting, taking things and tearing down buildings change no scores, for better or worse: attacking
players, villagers and golems, killing monsters, and opening, breaking or draining
containers. Where the victim or container is decides. Trading, visiting and
donating still count, and killing a Wanted player there still pays the bounty.

Add it with `/wc region tag <region> add reputation:lawless`. A base region is
about 512 blocks across; for a smaller place, make an overlay with `/wc pos1`,
`/wc pos2` and `/wc overlay create`.

## For other plugins

Add `Reputation` to `depend` or `softdepend` in your `plugin.yml`. Then, on the
main thread:

```java
ReputationApi reputation = getServer().getServicesManager().load(ReputationApi.class);
if (reputation != null) {
    reputation.getSettlementAt(player.getLocation()).ifPresent(id ->
            reputation.adjustScore(player.getUniqueId(), ReputationTarget.settlement(id), "trust", 5, "quest"));
}
```

## Data and backups

Data lives in `plugins/Reputation/data/reputation.mv.db`. `/worldcore backup`
includes it while the server runs, and WorldCore's README says how to restore. Stop
the server before copying the file yourself.

## Known limitations

- Players own the containers they place outside creative mode, but only since
  this was tracked. WorldCore tracks it. In
  settlements that another plugin made, older ones count as the settlement's:
  look at them and use `/reputation container <player>`, or set
  `event-capture.theft.containers: false`.
- Blocks that players placed inside a village's generated buildings before this
  was tracked count as the village's when destroyed. So do blocks placed by other
  plugins or commands. Set `event-capture.village-damage.enabled: false` if that
  is a problem. Rebuilding does not count toward amends.
- Nothing stops a Wanted player from letting a friend collect their bounty.
- Abandoned (zombie) villages become settlements too.
- Chest minecarts, chest boats, and blocks such as decorated pots, shelves and
  lecterns are not containers here, so taking from them is not theft.
- Passing through a settlement in a vehicle may not count as a visit until the
  player gets out.
- Rescue cooldowns and who attacked first are kept in memory and reset on
  restart.
- Stolen items only count as returned if they are exactly the same: a tool that
  was used since doesn't. Nothing taken or returned in a viewing where a bundle
  was used on the container counts toward amends.
- A golem only counts as rebuilt if a player places its pumpkin last.
- Nobody is blamed for fire, lava, or TNT from a dispenser. TNT lit by redstone
  counts against whoever placed it, unless a piston moved it or the server
  restarted in between. A TNT minecart counts against whoever shot or destroyed
  it, or else whoever placed it. Players who are offline by then aren't blamed.
- A villager belongs to the first settlement it is seen in and keeps it when
  moved, even into another settlement.
- Golems built by players never attack outlaws, and none do on Peaceful; the
  game doesn't allow it.
- Commands find players by the name WorldCore last saw them join with. Players
  who have not joined since WorldCore was installed are only found while the
  server remembers them (`usercache.json`), and lists show their id.
- Putting a hopper under a settlement's container, or another player's there, is
  one theft, however much it takes, and removing the hopper doesn't undo it.
  Hoppers are checked when placed under a container, or when a chest above one is
  joined to a settlement's chest. Hopper minecarts are not checked.

## Upgrading

An existing `config.yml` keeps working: missing sections use the defaults, so
the consequences above turn on. The `settlements` and `auto-settlements` sections
are no longer used. The latest WorldCore is required; it deletes the settlements
administrators drew by hand, and their scores are left unused. Players with enough
recorded hostility toward others are Wanted right away; on servers where PvP is
normal, set `wanted.enabled: false`. Values already in the file win, so change
hostility's `decay-per-day` from `0.2` to `1` yourself to get the new default.

A database made by a version with other tables is refused, and the plugin does not start. Use the
version that made it, or move the file away to start without data.

The `scheduling` section and the settings that chose a category for each event (such as
`attack-category`, `hostility-category` and `trust-category`) no longer exist, and only give a warning.
Events always use `trust`, `commerce`, `protection`, `exploration` and `hostility`. Those five now always exist, so one that
you removed from `categories` is back with its default settings. `standing.crime-category` is still there.

In `event-capture.combat`, `attack-delta` and `kill-delta` are now `attack-hostility-delta` and
`kill-hostility-delta`. The old names are ignored with a warning, so rename them to keep your own values.

## Building

```
make test        # run the test suite
make build       # test and build a jar for the default Paper target
make build-all   # test and build a jar for every supported Paper target into dist/<target>/
make clean       # remove all build output
```

`make build-all` builds the targets in parallel; limit how many run at once with
`make build-all JOBS=2`. The supported Paper targets and their Java releases are
listed in the `PAPER_TARGETS` variable in the `Makefile`.

The build downloads `worldcore-api` and `worldcore-testing` 1.0.0-SNAPSHOT for each Paper
version from the Forgejo package registry set in `gradle.properties`. Reading it
needs no token.

`.forgejo/workflows/ci.yml` builds and tests every Paper version on each push to
`master`, pull request and `v*` tag. Pushes to `master` and pull requests that
change no source or Gradle files are skipped; the `paths` lists in the workflow
say which files count. As each one passes, a push to `master` publishes
snapshots of the installable jar as `dev.example:reputation`, with versions
ending in `-26.1-SNAPSHOT` and so on. A tag such as `v1.0.0` publishes
`1.0.0-26.1` and so on, then creates a release without attached files.
Publishing needs the Actions secret `PACKAGES_TOKEN`: an access token with the
`write:package` scope.
