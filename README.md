<img src="docs/media/discfx-icon-x536.png" alt="DiscFX" width="18%">

<a href="https://modrinth.com/mod/disc-fx"><img src="https://img.shields.io/modrinth/dt/n5yZ4f2g?style=for-the-badge&logo=modrinth&color=%2300AF5C" alt="Modrinth downloads"></a>

## About

**Enchant your music discs and turn any jukebox into a visual show.**

Drop an enchanted disc into a jukebox and the party starts: a mirror ball drops from the ceiling, colored beams sweep the room, lasers rise and fall, the floor lights up, smoke jets fire on the beat… When the song ends, everything fades away.

Each effect is an **enchantment you put on the disc**. Mix and match them to build your own show: a quiet disc with just a spotlight, or a full club night with every effect at once.

<table>
  <tr>
    <td width="50%">Disco Ball I enchantment</td>
    <td width="50%">Disco Ball I + Dance Floor II + Gloom enchantments</td>
  </tr>
  <tr>
    <td width="50%"><img src="docs/media/effect-discoball.png" alt="Disco ball effect"></td>
    <td width="50%"><img src="docs/media/effect-discoball-dancefloor-gloom.png" alt="Disco ball, dance floor and gloom effects"></td>
  </tr>
</table>

<h3 align="center">

  Disc FX is compatible with [URL Custom Discs](https://modrinth.com/plugin/url-custom-discs)!

</h3>

## How it works

1. Craft a **Disc Enchanting Table** and enchant a music disc on it, or apply books enchanted on it with an anvil.
2. Put the disc in a jukebox.
3. Enjoy the show. It starts with the music and stops with it.

<div align="center">
  <img src="docs/media/enchanting-disc-and-combining-disc-enchantments.png" alt="Enchanting a disc & Combining disc enchantments">
</div>

- All enchantments **stack**: one disc can carry as many as you want. Use an anvil to combine them.
- In creative mode, the **DiscFX tab** has the table and every disc enchantment book, sorted by enchantment and level.

## The Disc Enchanting Table

Disc enchantments come from the **Disc Enchanting Table**, which works exactly like a vanilla enchanting table: bookshelves around it, lapis lazuli, levels, three offers.<br>
It only offers disc enchantments.

<img src="docs/media/disc-enchanting-table-crafting-recipe.png" alt="Disc enchanting table crafting recipe" width="50%">

## Enchantments

<img src="docs/media/disc-enchanted-book.png" alt="Disc enchanted book" style="image-rendering: pixelated;" width="50px">

| Enchantment | Level | Effect |
|---|---|---|
| **Disco Ball** | I | A spinning mirror ball appears above the jukebox, with colored light beams |
|  | II | Adds glitter, sparks, swirls and music notes |
| **Gloom** | I | Real vanilla darkness fog around the jukebox |
| **Strobe** | I | White flash on every bar |
|  | II | White flash on every beat |
| **Spotlight** | I | A spotlight follows one player, with a pool of light at their feet; it switches target every 10 s |
|  | II | One spotlight per player (up to 6) |
| **Dance Floor** | I | 5×5 glowing checkerboard floor |
|  | II | 9×9 glowing floor with random colors |
| **Laser** | I | 36 green lasers along the jukebox's bottom edges (9 per side), choreographed to the beat: sweep, wave, sway |
|  | II | Twice as fast choreography |
| **Smoke** | I | 4 smoke jets every 4 beats |
|  | II | 8 taller jets every 2 beats |
| **Confetti** | I | Confetti falling from the ceiling |
| **Groove** | I | Animals and villagers dance to the beat |
|  | II | All mobs dance, monsters included (they stop attacking) |
| **Euphoria** | I | Nearby players get Speed and Jump Boost |
|  | II | Adds Regeneration |
| **Mist** | I | Low-lying mist spreading from the jukebox (2 layers, 8-block radius) |
|  | II | Thicker mist (3 layers, 12-block radius) with more swirls |
| **Pyro** | I | 4 flame columns every 4 beats (harmless) |
|  | II | 6 taller blue soul-fire columns every 2 beats |
| **Shockwave** | I | A ring spreads across the floor from the jukebox on every bar |
|  | II | Every 2 beats, and players hit by the wave hop |
| **Tesla** | I | A lightning arc to a nearby copper or iron block on every beat |
|  | II | 3 arcs on every beat |
| **Equalizer** | I | 8 glowing bars around the jukebox bouncing to the beat |
|  | II | 12 taller bars |
| **Aurora** | I | Green and purple light curtains waving under the ceiling |
| **Light Rain** | I | Glowing drops falling from the ceiling |
| **Hologram** | I | The playing disc floats large above the jukebox, spinning |
| **Fireflies** | I | Fireflies drift around the jukebox |
| **Moving Heads** | I | 4 beams from above sweep the dance floor in figure-eights |
|  | II | 8 faster beams |
| **Tempo** | I | The show follows the disc's rhythm (vanilla discs) |

Tempo doesn't do anything on its own: it changes the rhythm of the other effects.

## Commands

**Tempo.** The effects pulse on the beat. Vanilla discs have built-in tempos (estimates); for any other disc, or to fine-tune one, hold the disc and set it yourself:
- `/discfx tempo <bpm>`: sets the disc's tempo, for example `/discfx tempo 128`.
- `/discfx tempo <bpm> <delay>`: also sets the delay in seconds before the first beat, for songs with an intro.<br>For example `/discfx tempo 128 2.5`.
- `/discfx tempo clear`: removes the setting.

The tempo is saved on the disc itself and takes priority over the built-in one.

**Spotlight particles.**

- `/discfx spotlight particles on` / `off`: adds a ring of particles around the feet of spotlit players (off by default).

## Requirements

- **Fabric** (with **Fabric API**) or **NeoForge**: pick the file for your loader
- Install on **both the server and the clients**. The server runs the show; clients need the mod for the models (ball, beams, floor tiles).

## Photosensitivity warning ⚠️

The **Strobe** enchantment produces fast white flashes. Avoid it if you or your friends are sensitive to flashing lights.

## License

DiscFX is licensed under the **GNU LGPL 3.0** (`LGPL-3.0-only`): see [LICENSE](LICENSE.md).
You can use the mod freely and depend on it from another mod; anyone who modifies this code and redistributes it must publish their changes under the same license.
