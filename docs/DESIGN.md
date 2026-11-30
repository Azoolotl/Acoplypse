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
- Destructive work is bounded to 6,000 removed blocks per activation in the current engine; per-tick batching is a follow-up optimization.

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
- Pyroclasm: eight targeted meteors; approximately 15-block impact zones.
- Tempest: 50-block storm; twelve targeted lightning strikes; final shockwave.
- Terraform: 50-block seismic field; rising pillars and a 30-block collapse zone.
- Frostbane: 45-block freeze field; ice growth and shatter wave.
- Solaris: 50-block energy sphere; 30-block destructive supernova.

## Guardians
Vorthax (Voidheart), Ignivar (Pyroclasm), Raijin (Tempest), Terragorn (Terraform), Glacius (Frostbane), Solarius (Solaris).
Each guardian has three phases, a custom boss bar, signature attacks, unique visuals, and cosmetic/relic rewards. Guardians never drop the actual gems.

## Safety and performance
- Protect bedrock, barriers, command blocks, and block entities by default.
- Optional block blacklist/whitelist and claim-protection integration.
- Configurable destruction radius, damage multiplier, and blocks processed per tick.
- Server validates every activation and cooldown.
- Owner and scoreboard teammates are excluded from harmful ability effects.
- Terrain destruction never regenerates automatically.
- Disabling terrain destruction leaves visual and entity effects functional.

## Milestones
1. Core framework: items, offhand passives, activation, cooldowns, admin commands (initial scaffold committed; passive details and persistence still need completion).
2. Destruction engine: shared spherical terrain destruction, protected-block filtering, bounded removal count, visual impact, hostile-only damage helper, and owner/team immunity (initial engine committed; per-tick batching and claim integrations remain).
3. Six complete abilities and animations/effects.
4. Six guardian bosses.
5. Textures, particles, sounds, client effects, and polish.
6. Dedicated-server and multiplayer testing; build and release JAR.
