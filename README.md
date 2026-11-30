# APOCALYPSE

A Minecraft Java 1.21.11 Fabric mod adding six admin-exclusive legendary gems with destructive abilities, offhand passives, cooldowns, and guardian bosses.

## Development target
- Minecraft: 1.21.11
- Fabric Loader: 0.20.1
- Fabric API: 0.141.6+1.21.11
- Java: 21

## Design
See `docs/DESIGN.md` for the finalized gameplay and implementation specification.

## Status
Milestones 1–2 and all six active abilities are implemented in source: Voidheart Collapse, Pyroclasm's eight-meteor Apocalyptic Eruption, Tempest's twelve-strike Divine Tempest, Terraform's World's End, Frostbane's Absolute Zero, and Solaris's Supernova. The server-side destruction engine includes bounded spherical blasts and shockwaves, protected-block filtering, and OP-only diagnostics. An initial six-guardian encounter framework is also implemented with tuned mob bases, boss bars, three phases, and themed attacks. Admin commands: `/apocalypse guardian spawn <id>` and `/apocalypse guardian despawnall`. GitHub Actions compiles and packages the mod; gameplay and multiplayer testing are still pending.
