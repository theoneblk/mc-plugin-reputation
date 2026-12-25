# mc-plugin-reputation

A Paper plugin that tracks per-category reputation between players, and
between players and settlements. The settlements themselves are kept by
WorldCore, which is required.

## Features

- **Settlements**: every settlement WorldCore has counts, whether it is a
  generated village WorldCore found or one an administrator made with
  `/wc settlement`.
- **Categories** defined in `config.yml`.
- **Scores** per player, toward each settlement and each other player.
- **Event capture**, each part separately configurable under `event-capture`:

  | What happens | Effect |
  |---|---|
  | Hitting or killing a player (also with TNT, crystals, beds, respawn anchors, lightning, or a pet), unless they attacked first or are Wanted | hostility toward them, and toward the settlement it happens in |
  | Killing a monster in a settlement (up to a daily limit) | protection toward the settlement, and works off hostility |
  | Breaking a protected container in a settlement, or taking items from one | hostility up and trust down with the settlement |
  | Hurting or killing a villager of a settlement, or killing its iron golem | hostility up and trust down with the settlement |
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
  | Trusted | lower prices, may put hoppers under protected containers |
  | Honored | lowest prices |

- **Redemption**: fines, donations, and defending the settlement work off
  hostility.
- **Amends**: undoing the damage within a day gives back part of what an offense
  cost: returning stolen items, replacing a destroyed container, building a new
  iron golem, or curing a zombie villager after killing a villager.
  `/reputation me` lists what you can still do.
- **Wanted**: a player who keeps attacking others can be attacked by anyone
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
3. Edit `plugins/Reputation/config.yml` to add, rename, or remove categories;
   every option is documented there. Invalid YAML and values of the wrong type
   are errors: the plugin does not start, or a reload keeps the previous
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
- `/reputation bounty <player> <emeralds>`, `bounty cancel <player>`: put
  emeralds on a Wanted player who attacked you, or take them back. Whoever kills
  the player gets them, unless they have left the server by then; the bounty
  then stays. Requires `reputation.bounty` (default: everyone).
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
instead. To create, rename, resize, delete, or list settlements, use WorldCore's
`/wc settlement`.

Nothing done in creative or spectator mode counts, nor by players with
`reputation.bypass` (default: nobody). Fines, donations, and bounties can't be
paid in creative mode.

## WorldCore

WorldCore is required: without it the server refuses to load Reputation, and if
WorldCore fails to start Reputation disables itself. Reputation looks settlements
up in WorldCore and keeps none of its own, so a new, renamed, or resized
settlement counts at once. Which generated villages become settlements is set in
WorldCore's `config.yml`. Scores are stored under a settlement's WorldCore id:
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
  - `wanted`: "<player> is now Wanted for attacking other players.", recorded
    on the settlement at the player's location, or on the base region there,
    when the player becomes Wanted. Nothing is recorded when they are offline.

Startup, reload, and clearing Wanted status record nothing.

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

- Players own the containers they place, but only since this was tracked. In
  settlements set up by an administrator, older ones count as the settlement's:
  look at them and use `/reputation container <player>`, or set
  `event-capture.theft.containers: false`.
- Nothing stops a Wanted player from letting a friend collect their bounty.
- Abandoned (zombie) villages become settlements too.
- `protected-blocks` matches exact block types, so each dyed shulker box color
  has to be listed separately.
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
- Hoppers are checked when placed under a container, or when a chest above one is
  joined to a settlement's chest. Hopper minecarts are not checked.

## Upgrading

An existing `config.yml` keeps working: missing sections use the defaults, so
the consequences above turn on. The `settlements` and `auto-settlements` sections
are no longer used: make those settlements again with `/wc settlement`, where
their scores start from zero. Players with enough
recorded hostility toward others are Wanted right away; on servers where PvP is
normal, set `wanted.enabled: false`. Values already in the file win, so change
hostility's `decay-per-day` from `0.2` to `1` yourself to get the new default.

A database made by a version with other tables is refused, and the plugin does not start. Use the
version that made it, or move the file away to start without data.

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

The build downloads `worldcore-api` and `worldcore-testing` 1.0.0 for each Paper
version from the Forgejo package registry set in `gradle.properties`. Reading it
needs no token.

`.forgejo/workflows/ci.yml` builds and tests every Paper version on each push to
`master`, pull request and `v*` tag. Pushes to `master` and pull requests that
change no source or Gradle files are skipped; the `paths` lists in the workflow
say which files count. When all of them pass, a push to `master` publishes
snapshots of the installable jar as `dev.example:reputation`, with versions
ending in `-26.1-SNAPSHOT` and so on. A tag such as `v1.0.0` publishes
`1.0.0-26.1` and so on, then creates a release without attached files.
Publishing needs the Actions secret `PACKAGES_TOKEN`: an access token with the
`write:package` scope.

A tag also uploads each jar to Modrinth as a release. This needs the Actions variable
`MODRINTH_PROJECT_ID` and the Actions secret `MODRINTH_TOKEN`: a Modrinth token
with the `CREATE_VERSION` scope. The Minecraft versions listed for each jar are
`game` in the workflow's `modrinth` job; update them when a new patch version is
supported. Without `MODRINTH_PROJECT_ID` the upload is skipped.
