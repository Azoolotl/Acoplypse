# APOCALYPSE — Final Design

## Target
- Minecraft Java 1.21.11
- Fabric Loader 0.20.1
- Fabric API 0.141.6+1.21.11
- Java 21
- Mod ID: apocalypse

## Global rules
- Six legendary gems; no recipes, loot-table acquisition, or trading.
- Admin-only distribution.
- Sneak + right-click activates the held gem.
- Offhand gem provides its passive.
- Gems have infinite durability and drop on death.
- Cooldowns are server-authoritative and individually configurable.
- Terrain destruction is permanent.
- Owner and scoreboard teammates are protected from gem ability damage and harmful effects.
- Abilities use player-centered and aimed targeting.
- Terrain jobs are server-authoritative and processed in bounded batches: 2,048 candidate block positions per server tick, shared fairly across queued jobs.
- Each activation can remove up to 150,000 blocks. Spherical terrain jobs are capped at 30 blocks radius; directional shockwaves at 64 blocks long and 24 blocks wide.
- Terrain jobs skip unloaded chunks rather than forcing chunk generation. Admin test blasts suppress block drops.

## Gems
| Gem | Offhand passive | Active | Cooldown | Target |
|---|---|---|---:|---|
| Voidheart | Resistance II, knockback resistance | Collapse | 50s | Aimed |
| Pyroclasm | Fire Resistance, Strength II | Apocalyptic Eruption | 60s | Aimed |
| Tempest | Speed III, Jump Boost II | Divine Tempest | 45s | Player |
| Terraform | Resistance II, Regeneration II | World's End | 55s | Aimed |
| Frostbane | Resistance II, Slowness immunity | Absolute Zero | 50s | Player |
| Solaris | Regeneration II, Night Vision, Strength II | Supernova | 60s | Player |

## Ability targets
- Voidheart: 45-block pull field; 25-block destructive implosion.
- Pyroclasm: eight staggered, entity-tracking meteors; 15-block permanent impact zones; 45 damage, ignition and knockback for unprotected entities.
- Tempest: 50-block storm; twelve targeted lightning strikes; final shockwave.
- Terraform: 50-block seismic field; rising pillars and a 30-block collapse zone.
- Frostbane: 45-block freeze field; ice growth and shatter wave.
- Solaris: 50-block energy sphere; 30-block destructive supernova.

## Implemented active abilities
- **Voidheart — Collapse:** aims 40 blocks forward; pulls unprotected living entities within 45 blocks toward the center; queues a 25-block permanent implosion; deals 30 damage inside the implosion.
- **Pyroclasm — Apocalyptic Eruption:** aims 35 blocks forward; launches eight meteors at three-tick intervals. Each meteor tracks a distinct nearby unprotected living target when available, otherwise lands in a spread pattern around the aim point. Meteors descend over 20 ticks, then create a 15-block permanent impact, deal 45 damage, ignite targets for eight seconds, and apply knockback. Terrain jobs are queued without block drops.
- **Tempest — Divine Tempest:** centers a 50-block storm on the caster and calls twelve enemy-seeking lightning strikes at four-tick intervals. Each strike deals 24 damage in a 5.5-block radius with knockback. Eight ticks after the final strike, a 48-block-long, 13-block-wide permanent directional shockwave deals 34 damage and launches unprotected targets forward. Terrain jobs are queued without block drops; lightning is simulated server-side to preserve owner/team immunity and avoid incidental fire.
- **Terraform — World's End:** aims 35 blocks forward; opens a 50-block seismic field, then raises eight staggered dust pillars that deal 22 damage and launch nearby enemies upward. The sequence ends in a 30-block permanent collapse dealing 30 damage. Terrain is queued without block drops.
- **Frostbane — Absolute Zero:** centers a 45-block freeze field on the caster. Unprotected targets receive Slowness VI for five seconds; an expanding frost ring builds around the field before a shatter wave deals 32 damage to the originally frozen targets and launches them outward. The Frostbane offhand passive also removes Slowness from its bearer.
- **Solaris — Supernova:** centers a 50-block energy sphere on the caster. Enemies in the outer field take 18 damage; those inside the 30-block core take 48 damage and are blasted away. The core is a permanent terrain-destruction sphere, queued without block drops.

## Guardians
Vorthax (Voidheart), Ignivar (Pyroclasm), Raijin (Tempest), Terragorn (Terraform), Glacius (Frostbane), Solarius (Solaris).

The first server-side encounter framework is implemented using tuned vanilla hostile-mob bases: Vorthax (Wither), Ignivar (Blaze), Raijin (Warden), Terragorn (Ravager), Glacius (Stray), and Solarius (Evoker). Each receives a unique name, glow, tuned health/damage/movement/knockback resistance, a nearby-player boss bar, three health phases, and a guardian-themed pulse attack. Phase two and three increase pressure; the final phase adds regeneration and stronger attacks. Admins can summon one with `/apocalypse guardian spawn <id>` and clear tracked encounters with `/apocalypse guardian despawnall`. These are a functional first pass: custom models, bespoke attack projectiles, arena mechanics, and relic rewards remain future work. Guardians never drop the actual gems.

## Safety and performance
- Protect bedrock, barriers, command blocks, portal blocks, reinforced deepslate, and block entities by default.
- Optional block blacklist/whitelist and claim-protection integration.
- Destruction queue currently uses fixed safety limits; configurable radius, damage multiplier, and tick budgets remain planned.
- Server validates every activation and cooldown.
- Owner and scoreboard teammates are excluded from harmful ability effects.
- Terrain destruction never regenerates automatically.
- Disabling terrain destruction leaves visual and entity effects functional.

## Admin diagnostics
- `/apocalypse pending` — reports the number of queued terrain jobs.
- `/apocalypse test sphere <radius>` — OP-only permanent sphere test, radius 1–30, no block drops.
- `/apocalypse test shockwave <length> <width>` — OP-only permanent directional test, length 1–64 and width 1–24, no block drops.

These development test commands permanently alter terrain and should only be used in a backed-up test world.

## Milestones
1. Core framework: items, offhand passives, activation, cooldowns, admin commands (initial scaffold committed; passive details and persistence still need completion).
2. Destruction engine: shared spherical and directional-shockwave jobs, protected-block filtering, bounded per-tick processing, unloaded-chunk avoidance, visual impacts, and a shared owner/team damage-protection helper (initial implementation committed; compile/gameplay validation, claim integrations, cancellation, and config remain).
3. Six complete abilities and animations/effects (Pyroclasm's initial eight-meteor volley and Voidheart's Collapse are implemented; gameplay balancing and tests remain).
4. Six guardian bosses.
5. Textures, particles, sounds, client effects, and polish.
6. Dedicated-server and multiplayer testing; build and release JAR.
