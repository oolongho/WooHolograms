[简体中文](README.md) | [English](README_en.md)

# WooHolograms

[v1.3.0 changelog and upgrade guide (Chinese)](CHANGELOG.md)

🍵 A Hologram plugin, with rich and detailed functions, and GUI for easier use

## Features

- **Multiple display types**: Text, item, block, player head, custom entity
- **New action system**: Interaction-entity-based precise clicks, per-line/page dual-layer actions, four click gestures plus ANY, extensible action types and scoped cooldowns
- **Layout freedom**: Per-line X/Z offset independent grouped rendering, supporting staggered, waterfall, and dual-column layouts
- **Visual effects**: Brightness, alignment, background opacity/color, billboard, chroma
- **Animation system**: Wave, typewriter, blink, scroll, gradient, custom animations
- **Performance**: Display Entity, incremental rendering, object pools, pre-compiled animations, spatial indexing, viewer sessions and placeholder caching
- **Full-chain debug logging**: Enable debug to view the complete click routing
- **Folia support**: Full compatibility with regionized multithreading
- **GUI management**: Search, multi-select, private previews, conditions, animations, templates and history
- **Conditions**: Permission, world, level, gamemode, weather, time, sneak, held item, PlaceholderAPI and all/any/not groups
- **Page tools**: Auto rotation, undo/redo, templates, private preview, entity following, held-item snapshots and CraftEngine selection
- **Data migration**: Import from HolographicDisplays, CMI, FancyHolograms and DecentHolograms
- **DH API compat**: Auto-takes over plugins depending on DH API

## Quick Start

1. Place `WooHolograms-1.3.0.jar` in `plugins/` directory
2. Restart server
3. Use `/wh create <name>` to create a hologram
4. Use `/wh stats` for runtime statistics and `/wh validate` to validate files
5. Use `/wh reload holograms` to reload hologram files only
6. Use `/wh` to open the browser or `/wh gui <name>` to open a specific hologram

## v1.3.0 Workbench

- **Browser:** Search, filter and sort. Left-click opens a hologram; right-click selects up to 108 across pages. The compass jumps to a page of 36 entries. Bulk edits run in slices. Leaving the progress screen stops remaining items without rolling back completed changes.
- **Overview:** Manage pages, lines, display properties, XYZ transforms, interpolation, actions and private 10-second previews. Right-click the source page, then left-click the destination to swap. Choose a default page, rotation membership and interval (0 disables rotation). Search CraftEngine IDs when the hook is available.
- **Conditions:** Edit all/any/not groups for a hologram, page, line or action. Test as yourself and confirm Apply to replace the selected rules. Balance requires a working Vault placeholder; board data needs a registered provider. Closing discards unsaved drafts.
- **Interaction:** Override hitboxes, offsets, click routing, hand, attack, line of sight, debug boxes and cooldowns per hologram. The master switch stays in `config.yml`.
- **Animations:** Open from a text line to apply or remove an animation. Right-click a custom entry to edit keyframes, pause, bounce and loops. The forward sequence is limited to 12,000 ticks; 0 loops means infinite. Renaming or deleting does not rewrite references.
- **Libraries:** Styles copy display settings. Templates support preview, placement and bulk creation (up to 36). Only line content expands `{name}` and `{creator}`, never action commands. Files live in `styles/`, `templates/` and `animations/`.
- **History:** Normal GUI edits queue a save. Refresh to inspect status. Commands and GUI share up to ten undo steps per hologram for 32 recent holograms in memory. A combined snapshot size over 262,144 characters clears that object's history. Restoring `.bak` or `.recovery` requires a clean object and unchanged disk file.
- **Maintenance:** Inspect sessions, entities, placeholder entries, pending writes and failures. Reload individual resources or one hologram. Type cancel to return from chat input; requests expire after 120 seconds.

Opening requires `wooholograms.command.gui`. Operations check their own command permissions. Grant `wooholograms.edit` only to trusted editors: it includes action editing. Global animation management requires `wooholograms.command.animation`. Template and style file management requires `wooholograms.command.template`; placing a template also requires create permission.

## 📖 Full Documentation

Visit the [Wiki](https://github.com/oolongho/WooHolograms/wiki) for complete documentation

---

❤️ The author is a beginner developer. Feedback and suggestions are welcome!

⭐ If you find this useful, please give a Star!
