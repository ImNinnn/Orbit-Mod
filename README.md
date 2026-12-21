# Orbit

**Website: [orbitcosmetics.dev](https://orbitcosmetics.dev)** · [Creator guide](https://orbitcosmetics.dev/guide.html)

**The ultimate QoL and Utility Mod** for Minecraft Java Edition **1.20.1 to 26.4** (Fabric, Forge 1.20.1, NeoForge
1.21.1): your HUD, recordings, screenshots, mods, accounts and friends in one client-side mod, with cosmetics and
emotes that other Orbit players see on any server.

* HUD components: coordinates, keystrokes, armour, inventory, arrow count, the music you play, your party and more,
  placed and sized anywhere on the screen. **Looking at** tells what is in front of you.
* Videos: hold **F2** for three seconds to record the game (picture and game sound), press it once to stop; watch,
  trim, crop, rotate, rename and favorite them in the game, and send them to friends (20 MB at most).
* Screenshots: F2 shows a preview to edit, favorite, copy or send the picture; a library to browse them, and an
  editor to draw on, crop, rotate and rename them.
* Content: find, install and update mods, resource packs, shaders and datapacks in the game (Modrinth, CurseForge and
  the Gravity Studios catalogue), and change the settings of any mod.
* Accounts: switch between Microsoft and offline accounts without restarting the game.
* Friends: friend requests (or import your Minecraft friends), group chats, and private chats with optional
  end-to-end encryption, with pictures, videos, cosmetics and world invites.
* Parties: go to a server or world together and see each other's health and gear; compare your mods first.
* Hosting: put a singleplayer world online for your friends in two clicks (with the optional e4mc mod).
* Zoom: hold **C**, scroll to zoom more or less.
* Cosmetics: wear your own Blockbench models, animated, with physics and particles. They follow the player's real
  animated body, including custom player models from Entity Model Features packs such as Fresh Animations.
* Emotes: Blockbench animations of the player's body (or the whole player), played from an emote wheel (hold **R**).
* Orbit Cloud: every Orbit player on the same server sees your cosmetics and emotes. Servers need nothing
  installed, and players without the mod join and play normally.

| Minecraft | Loader | File |
|---|---|---|
| 1.20.1 | Fabric | `Mod/versions/1.20.1/build/libs/orbit-mod-mc1.20.1-<version>.jar` |
| 1.20.1 | Forge 47+ | `Mod/versions/1.20.1-forge/build/libs/orbit-mod-mc1.20.1-forge-<version>.jar` |
| 1.21, 1.21.1 | Fabric | `Mod/versions/1.21.1/build/libs/orbit-mod-mc1.21.1-<version>.jar` |
| 1.21.1 | NeoForge 21.1+ | `Mod/versions/1.21.1-neoforge/build/libs/orbit-mod-mc1.21.1-neoforge-<version>.jar` |
| 1.21.6, 1.21.7, 1.21.8 | Fabric | `Mod/versions/1.21.8/build/libs/orbit-mod-mc1.21.8-<version>.jar` |
| 1.21.9, 1.21.10 | Fabric | `Mod/versions/1.21.10/build/libs/orbit-mod-mc1.21.10-<version>.jar` |
| 1.21.11 | Fabric | `Mod/versions/1.21.11/build/libs/orbit-mod-mc1.21.11-<version>.jar` |
| 26.1, 26.1.1, 26.1.2 | Fabric | `Mod/versions/26.1/build/libs/orbit-mod-mc26.1-<version>.jar` |
| 26.2 | Fabric | `Mod/versions/26.2/build/libs/orbit-mod-mc26.2-<version>.jar` |
| 26.3 | Fabric | `Mod/versions/26.3/build/libs/orbit-mod-mc26.3-<version>.jar` |
| 26.4 | Fabric | `Mod/versions/26.4/build/libs/orbit-mod-mc26.4-<version>.jar` |

Install the jar for your Minecraft version and loader in `mods/`:

* Fabric: with Fabric Loader 0.20.1+ and Fabric API. Java 25 for 26.x, 21 for 1.21 to 1.21.11, 17 for 1.20.1.
* Forge 1.20.1: Forge 47 or newer, nothing else.
* NeoForge 1.21.1: NeoForge 21.1 or newer, nothing else.

The Forge and NeoForge jars are for mod sites and launchers, which update them: they do not update themselves.
Orbit is client-only: servers do not need it.

## For players

### Orbit's buttons

The title and pause screens show your player on one side of Minecraft's buttons, with **Wardrobe** (the Orbit
menu) and **Players** (pause screen) under its feet, and Orbit's buttons on the other side: **Host**, **Social**,
**HUD components**, **Content**, **Media**, **Account** and a square **Settings** button beside it. On the pause menu, the player, the
buttons under it and the stack line up with Save and Quit (one row lower than on the title screen). Social shows how many unread messages and friend requests you have.
News from the Orbit team ("Summer Cosmetics!") shows in a box under **Wardrobe** while it lasts (in the top left
corner on small windows); a new one shows at once. In the Featured
Catalog, the item you pick shows on the player without a selection tint.
With Essential installed, your player moves to the left edge of the screen and Orbit's buttons to the right edge.

**With Essential.** A square button beside Options switches the menu between Orbit's buttons and Essential's (it shows
Essential's own logo, read from Essential); with Essential's menu, the lobby gives way to Minecraft's title screen. On
the Multiplayer screen Essential's tabs are hidden: Orbit's tabs are **Favorites**, **Friends** (Orbit friends' worlds
and the servers Essential friends play on), **Recommended** and **Discover** (Essential's). The mod installed last
gives way once: its keys are unbound and its screenshot preview turned off (you can set them again), and Orbit's
Discord status, which names both mods, takes the place of Essential's.

When their names don't fit, the buttons turn square (their names show when you point at them); on very small
windows they line up along the top. In the settings, **Grid background** and **Minecraft buttons** switch Orbit's
screens to Minecraft's own menu background and button texture, and **Grid style** makes the grid move, in two layers
(as in Galaxy's Orbit theme; moving at first on 26.1 and later); small windows (Host, Statistics, dialogs) always
sit on Minecraft's blurred background.

**Set up Orbit** (at the top of Orbit's settings) goes through the main settings page by page: the main menu and its
title, Orbit's look (background, buttons, the Orbit look pack), other players, the chat and Orbit Cloud.

**Main menu lobby** (in the settings, Minecraft 26.1 and later; **In a party** at first, or **Always**, or never): You and your party stand in the world or server you last left, seen from above, with the light and the weather it had (rain with its splashes, snow); a
member who is playing shows where (click it to join them). Click a player for their menu, yourself to play an emote,
and the **+** to invite a friend. Party messages are written and shown right there, and as bubbles over the players.
Blocks that would hide a player are left out. Blocks give off their particles (torches, portals, campfire smoke, the biome's ash), and what players wear
its own. Players keep the models of packs for Entity Model Features. Without a world yet, everyone stands on the grid. While
it is on (and with Minecraft's menu too, unless **Save the world for the lobby** is off), Orbit saves the blocks around
you (64x64) to `Orbit/.lobby` when you leave; they stay on your computer.
Screens opened from it show the scene too. A button beside the settings (beside the Wardrobe in Minecraft's menu)
switches menus, the buttons sliding to their places, as they do when a party begins, while the lobby's blocks come in
a wave from the players out (or go back in one) and the panorama and the darker top and bottom fade. Behind the
blocks is the sky of the world you left (the Overworld's at that time of day, the Nether's fog, the End's sky with its
flashes), with Orbit's grid over it. The mouse wheel zooms in and out. Along the top, Orbit's settings come before
Minecraft's Options; Minecraft's buttons keep Minecraft's look (the Orbit look pack gives them Orbit's). Nothing to stand on: players swim
in the air. The title (Minecraft's or Orbit's) is a setting of its own, for either menu (every version: Orbit's
title over Minecraft's menu on 1.20.1 too). The rain and snow are drawn larger than in the game so
they show from above; with Particle Rain installed, its weather is in the lobby instead (its rain
and snow, sandstorms in deserts, fog, ripples on water).

**Panorama from your last world** (in the settings, on at first; every version): Minecraft's main menu shows a panorama
taken where you last left a world, from your eyes, instead of its own. Orbit takes the six pictures (1024x1024) to
`Orbit/Panorama` when you leave (they are not screenshots: no notification); they stay on your computer. They face
straight ahead and stay level even with a camera mod that tilts or sways the view (Camera Overhaul). The **Orbit look** resource pack (in Minecraft's resource packs, off at
first; every version and loader) gives Minecraft's buttons, sliders, fields and tabs Orbit's look everywhere (on
1.20.1, where Minecraft draws text fields without a picture, those stay Minecraft's).

In the main menu, the emote wheel's key plays an emote, which your party sees in its lobby. A click on your player
opens a menu: emote, wardrobe, your page, start a party. In the lobby, players look at the mouse (and around), and the
sneak and jump keys move yours, for your party too.

The first time you start the game with Orbit, it asks you to accept the
[Terms of Service](https://orbitcosmetics.dev/terms.html) and [Privacy Policy](https://orbitcosmetics.dev/privacy.html).
Until you do, Orbit does not connect to Orbit Cloud (it asks again on the next start, or from Social).

**Statistics** shows your page: your pronouns and description, the outfit you chose (on your player, at the
right; set them with **Edit**, with the page's colour), friends, time played (in worlds and on servers, counted by Orbit), your
screenshots, cosmetics and emotes, and since when you use Orbit Cloud, on a background in the colour
you pick. Your friends can see it (click a friend's name in the Friends tab, the button in a conversation, or
Statistics in a server's Players menu) unless you turn off **Share statistics** in the settings, which hides it from them. Your page, time
played and screenshots taken are kept by Orbit Cloud for your account, so they are the same on every computer.

The featured items you claimed and your outfits follow your account too: on another computer, Orbit brings them back
when it starts (claimed items from the catalog, outfit cosmetics from Orbit Cloud's copies). A cosmetic or skin
that is on neither that computer nor Orbit Cloud shows as missing on its outfit (a red ✕; point at it to see what). The Players menu also has **Add friend** and **Block**. A friend's page has **Report**, which
sends their profile as it is to Orbit's moderators.

### Keys

All of Orbit's keys are in Controls, under Orbit: **B** the wardrobe, **R** the emote wheel (hold), **C** zoom
(hold), **H** Host, **J** Social, **I** Media, **N** Waypoints, **Z** chat peek (hold to see the whole chat without typing).
Not bound until you bind them: the quick menu (hold, point at a square and let go; see Quick menu), the HUD components editor, the next HUD profile, showing or hiding every cosmetic, and one key per emote wheel slot (plays that slot's emote).

### HUD components

**HUD components** (under Social, in the settings, in the quick menu, or with its key) shows every component
on the screen: drag one to move it (it snaps to the screen's edges and middle and lines up with the
others), drag its bottom right corner to resize it, and click it for its settings. Shift-click adds to what is
picked, and dragging over empty space picks everything in a rectangle: what is picked moves, resizes and is removed
together, and its shared settings change for all of it at once. Between two components next to each other, the
**link** button links them: linked components act as one (moved, resized and removed together) and stay edge to
edge when one gets longer; a click picks the whole group, a second click one member's own settings, and the link
button again unlinks them. A component's settings are **Style** (for the components
that have several), **In menus** (also show it over every menu, not only in game), **Background**, **Shown** (a
hidden component stays in the layout, dimmed in the editor), **Pinned** (see profiles below), **Make room**
(it moves down out of the way of the status effect icons and/or the boss bars while they show), the text colour
and the **accent colour** (the bar on the left, labels, pressed keys and the compass marker: Orbit red, any colour
or a hex code), **Reset size** and **Remove** (or Delete). The arrow keys move the one picked by a pixel (ten with
Shift). A component whose text gets longer grows away from the nearest side of the screen (to the left on the
right side, both ways in the middle). **Add component** lists them by category (Information, Player,
World, Social, Media & notes) with a live preview of each and a search, to add as many times as you like. At the
bottom of its categories, **Bundles** lists ready-made sets of linked components, added together and already in
place: *Survival hotbar* puts the arrows your bow shoots next beside the off hand slot with your helmet and
chestplate and what your off hand holds over them, and on the hotbar's other side the space left in your inventory
with your leggings and boots and what your main hand holds over it (durability in percent, in its durability bar's
colour; a piece you don't wear leaves no hole). Each column keeps to the hotbar's edge, so it never reaches over the
hearts or the hunger bar. *Vanilla replace* adds every component that restyles or adds to the game's own HUD: chat
tabs, scoreboard, effects, the ammunition on the hotbar's slots and your armour in a little hotbar (one already
there is kept, and a member docked where something else docks lines up beyond it). *Complete keystrokes* puts the
keystrokes with the clicks per second centred under them on the left of the screen. A group docked by the hotbar
follows it; any component or group dragged near the hotbar's sides docks there too, and **FPS** or **Player name**
also snaps over the hunger bar, against its right end and no wider than it, going up with the air bubbles and a
mount's hearts (in creative, where there is no hunger bar, right on the hotbar). There without a background, it is
only its text, fitted against the bar or the hotbar like the game's own numbers. **Align** (any component, *Auto* by default) keeps a component to its left edge, middle or right
edge as its text changes; linked over or under another, it lines up with that one's left edge, middle or right edge.
While you drag, the game's own HUD parts are outlined (the crosshair, hotbar, hearts, hunger bar, scoreboard, boss
bars, effects and chat), and a component or group dropped against a side of one docks to it and follows it: beside
the scoreboard it moves as the scoreboard grows or goes, under the boss bars it goes down when another shows, over the
chat it rises with the messages showing. By the crosshair, it goes where the crosshair goes: with
Crosshair Snapping moving the crosshair onto what you look at, and held still with it where
Unanchored GUI holds the crosshair still (*Lock Crosshair*, or while Crosshair Snapping pins it).
The magnet button by **Done** turns all snapping off (and on again): with it off, everything goes exactly where you
drag it.

* **FPS**.
* **Coordinates** (X, Y, Z) and **Rotation** (yaw, pitch and the direction you face): stacked, or on one line.
* **Keystrokes**: *Movement* shows W, A, S, D (with your own keys' names), the space bar, Sneak and Sprint, lit
  while pressed; *All keys* shows every key and mouse button you hold (side buttons too), in the order you pressed them, fading out
  when you let go (only while playing: nothing you type in the chat or a text field shows).
* **CPS & mouse**: clicks a second on each mouse button and a dot that follows the mouse and settles back in the
  middle, or only one of them. It is as wide as Keystrokes, to go under it.
* **Paperdoll**: your player, turned to the angle you type (or 15 degrees at a time with the arrows), following your body: it swings a little as
  you turn, and its head looks where you look.
* **Inventory**: the 27 slots above the hotbar, or one of their rows.
* **Compass**: a ribbon of directions with the way you look in the middle, or *Long*: as wide as the screen, only
  the directions (the main ones in the accent colour) fading out at its ends, over a thin line as wide as what you
  see (zooming in shortens it). In the Nether and the End it spins like the game's compass, unless set to work in
  **Every dimension**.
* **Armour**: *Full* lists your pieces with their durability, how much is left in percent, their names, or only
  the items (**Shows**; a piece with a quarter or less left is in the accent colour, or every piece in its
  durability bar's colour with **Durability colours**); **Helmet**, **Chestplate**, **Leggings** and **Boots**
  choose the pieces shown, and **Item on the right** puts the text before the items. *Hotbar* shows them in a small
  hotbar like Minecraft's, with durability bars. Dragged near the hotbar, it docks opposite the off hand slot or
  beside it (moving out of the way when the off hand holds something). **Empty slots: hide** shows only the
  pieces you wear, and **Hide if empty** hides it when you wear none.
* **Held item**: the item in your main hand or off hand, like full Armour (its count when it has no durability);
  **Hide if empty** hides it while that hand is empty. **Vanilla slots** (here and on full Armour) puts the items
  in the game's own hotbar slots, the off hand in its own.
* **Item amount**: how many of an item you carry (bundles and shulker boxes included), in a *Box*; *Hotbar* writes
  each bow's and crossbow's ammunition on its hotbar slot; *Arrows* shows what your bow or crossbow shoots next (the
  one you hold, else the first on your hotbar) and how many of exactly that you have, spectral and tipped arrows
  apart (in red at none, infinite in creative).
* **Space left in inventory**: how many of the 36 inventory slots are empty, or (*Used slots*) taken.
* **Time**: the world's day and time of day, or the real time. In the Nether and the End the world's time of day spins
  like the game's clock and the day count goes wild, unless set to work in **Every dimension**.
* **Biome** and **Dimension**: the biome and the dimension you are in, by the game's (or their mod's) names.
* **Looking at**: the block or entity under your crosshair, like the Jade mod, on two lines: its icon, name (an
  entity's health beside it) and the mod it is from; for a block, the weakest tool that makes it drop (a diamond pickaxe for ancient debris) with a tick when
  the item in your hand is enough and a cross when it is not, and a bar of how far you are in breaking it.
* **Last hit**: the last entity you hit, with its model, name and health, for 15 seconds after the hit.
* **Party**: your party's other members, with their heads, names (as the server shows them in its player list,
  ranks and colours included), health and hunger bars, and the server they play on when it is not yours (or
  *Compact*: heads and bars). *Vanilla* draws their hearts and shanks exactly as the game draws yours: poisoned,
  withered, frozen and hardcore hearts, absorption hearts, more rows closer together with health boost, blinking
  on loss and gain, shaking when low, the regeneration wave, hungry shanks with the hunger effect and jittering with
  no saturation left, and their mount's hearts while they ride. The other styles colour the bars by the same states
  (absorption in gold) and flash them when a member loses health or hunger; creative and spectator players show
  their game mode. Beside a member on the same network but another of its servers (another lobby or game), the top
  of their sidebar shows, which often names it. A mark on a head says when a member is dead (red cross), away from the game or in its menus
  (grey), or on another server (yellow); players of the same network (alpha.hypixel.net and mc.hypixel.net) count
  as on the same server. With [AppleSkin](https://modrinth.com/mod/appleskin) installed, their saturation shows on
  their hunger as AppleSkin shows yours, and their exhaustion under it (known in singleplayer, or on servers with
  AppleSkin when they have it too). Toggles choose what it shows of each member: health, hunger, experience,
  the armor bar, air, and their armor, held and offhand items (in a row; in the game's hotbar slots in *Vanilla*).
  With **Durability**, the items go one per row (off hand, main hand, armor) with their durability, as the armor
  component shows it. Invisible members' names are
  faded, and spectators' faded and in italics. It shows while you are in a party.
* **Chat**: a conversation over the game (see Friends and messages).
* **Media**: what plays on your computer, standard or **Big** (the cover on top). The cover, title, artist, buttons,
  progress bar and time can each be turned off. The buttons are clicked while the chat or a menu is open.
* **Note**: something you write (click it with the chat open, or **Write** in its settings).
* **Saved locations**: your nearest waypoints, how far they are and which way.
* **Near entities**: creatures (or only players) around you, with their heads and how far they are; the radius and the
  number of rows are yours. Invisible ones are left out.
* **Battery**: a laptop's battery, from the percentage you choose down.
* **Chat style**: the game's chat in the look of Orbit's: players' messages in bubbles (yours on the right), everything
  else in the middle like a separator. It stays where the chat is, with its size, scale and fading.
* **Scoreboard style**: the game's sidebar scoreboard in the look of Orbit's components, where it always is.
* **Effects style**: the game's status effects in the look of Orbit's components, where they always are, with a
  **Bar** of the time left (in the effect's colour) or a **Timer**; it blinks in the last ten seconds, and beacon
  effects have a gold edge.
* **Discord call**: who is in your call and who is talking, for systems without Discord's own overlay. **Connect** asks
  Discord for permission; it needs the official Discord app. Show only who is talking, names only of who is talking,
  or hide names or profile pictures. Discord only lets an app's testers connect: **Use your own app** asks with a
  Discord app you made yourself (the screen says how); its secret is only sent to Discord.

**Profiles** (in the editor's toolbar) are sets of components to switch between: **New**,
**Copy** (of the one in use), **Rename** and **Delete**. Pinned components are in every profile.
A quick menu square or a key (Next HUD profile, not bound until you bind it) switches profiles too.

**Layers** (the grid button in the toolbar) lists the components, the one drawn on top first: click one to pick
it, the arrows move it up or down a layer.

Components are drawn with the HUD, under the chat: menus (the inventory too), toasts and Orbit's notifications go
over them; only those set to show **In menus** are drawn over menus. Components that need a world show only in
one. F1 hides them with the rest of the HUD. They are kept in
`config/orbit_hud.json`.

### Waypoints

**N** opens your waypoints for this world or server: add one where you stand, rename, move, recolour, hide or remove
them. They show in the world with how far they are (their name when you look at them), on both compasses, and in the
**Saved locations** component. A key for a new waypoint can be bound in Controls. They are kept on your computer, in
`config/orbit_waypoints.json`.

### Chat: emojis and bubbles

Type `:sob:` in the game's chat or Orbit's chats and it becomes the emoji; while you type a name, the emojis it may be
are offered (click one, or press Tab for the first). Player names work the same way: Tab on the start of a name writes
the first player it can be (on the server, your friends, the party and group chats), Tab again the next, with the
others shown over the box; start a word with `@` to see them as you type. Names and emojis others write show as pictures too. A message of nothing but emojis is large
and has no bubble. A resource pack with emojis of its own replaces Orbit's for most of them. **Emojis** in the settings
turns all of it off.

With **Chat bubbles** on (in the settings; off at first), when a player near you writes in the game's chat, their
message shows over their head for a few seconds. Servers write chat in many ways: a line counts as a player's when it starts with the name
of someone on the server. A line is yours only if you just sent it (or it's the server's version of it); messages
bridged from Discord and the like are others'.

### Quick menu

The quick menu (hold its key, point at a square and let go) has nine squares you choose: **Customise** under it, or
**Quick menu** in the settings. Pick a square, then what it does: open a menu (Wardrobe, Social, Host, Settings,
Media, HUD components, Players, Statistics), take a screenshot, record, save an instant replay, send a command you set up
(a quick command), show or hide cosmetics, show or hide every HUD component or one
of them, switch HUD profile, change the camera, hide the HUD, wear one of your outfits or skins, or play an emote. **Reset** puts back
Orbit's usual layout. It is kept in `config/orbit_quick_menu.json`.

### Zoom

Hold **C** (change it in Controls) to zoom in 3 times. While zooming, the mouse wheel zooms further in or out
(from 1.25× to 60×), the camera turns smoothly like Minecraft's cinematic camera, and your hand is hidden.
Releasing the key goes back to your normal view and camera setting.

### Unlock camera

In second or third person (F5), hold **Left Alt** (change it in Controls) and move the mouse to turn the camera
around yourself without turning your head: you keep looking, and walking, where you did. Releasing the key puts the
camera back behind you. In first person the key does nothing.

### Screenshots

Taking a screenshot (F2) shows a preview in the top right corner instead of the chat message. Hover it for
**Edit**, **Favorite** (moves the file to `screenshots/favorites`), **Copy** (to the clipboard, as an image) and
**Send to friends**; click the picture to open it. Turn the previews off with **Screenshot previews** in the
settings.

The **Media** button opens the library: all your screenshots (or only the favorites) by day and month, in
small or large previews, with a search. Clicking one opens it: rename it (the name box), step through them with
the arrows, favorite, copy, send, show it in its folder or delete it. **Edit** draws on it (brush sizes, any colour
and opacity, undo and redo with Ctrl+Z and Ctrl+Y or Ctrl+Shift+Z), crops it (drag the handles), rotates it, and saves the result as a copy
("Copy of ..."), so the original stays as it was.

Copying uses the system clipboard tools (PowerShell on Windows, `osascript` on macOS, `wl-copy` or `xclip` on
Linux), because Minecraft runs without Java's desktop clipboard.

### Recordings

Hold **F2** for three seconds to start recording, and press it once to stop. The screenshot F2 takes when pressed is
dropped when the hold becomes a recording. Orbit records the picture and the game's own sound,
without Orbit's popups and private chats. The settings have the frame rate, quality, resolution, length limit, a
**World only** mode (no HUD, hand or menus), and whether the sound is recorded. Videos are saved in the game folder's
`recordings` folder; a recording interrupted by a crash is saved the next time the game starts.

**Sound sources** (in the recording settings) adds microphones and programs (Discord, for example) to what is recorded,
mixed into the video, each with its own volume. Programs are listed while they play sound; they need PulseAudio's or
PipeWire's tools on Linux, or Windows 10 2004 or later. On macOS only microphones can be added.

**Instant replay** (off by default): in a world, the last 10 seconds to 2 minutes of your game are always kept in
memory, and **Shift + F2** (or a quick menu square) saves them as a video. It uses the recording settings, works while
recording too, and starts over when those settings or the window's size change.

Videos are in the library with your screenshots: play them, rename, favorite, or **Edit** them (trim, crop, rotate,
mute) and save a copy or replace the original. A video of up to 20 MB can be sent in a chat; for a longer one, Orbit
offers to compress or trim it. Orbit Cloud deletes videos over 8 MB after 7 days, and takes 200 MB a day from each
player.

Encoding and playing need [ffmpeg](https://ffmpeg.org): the installed one is used, or Orbit offers to download one
(about 30 MB, from Maven Central, checked against its SHA-256).

### Content

**Content** lists your mods, resource packs, shaders and datapacks: turn them on or off, update or remove them.
**Browse** searches Modrinth, CurseForge and the Gravity Studios catalogue, filtered to what fits your game. Orbit
tells what your files are by asking these sources with the files' hashes. CurseForge is reached through Orbit Cloud,
or directly with your own key in the settings. With Orbit Cloud off, there is only Modrinth (and CurseForge with your
key), and no icons. Datapacks listed there go into every new world.

A mod's **Settings** opens its own settings screen; if it has none, Orbit turns its config file into one, or opens it
in a text editor.

**Comparing mods.** Before joining a world an Orbit player hosts, or with a party member, Orbit shows whose mods
differ and downloads what you are missing. Your list is shared through Orbit Cloud with your friends, your party and
the players joining a world you host; hide single mods with the eye, or turn **Share mod list** off in the settings.

### Accounts

**Account** switches between your accounts without restarting the game (outside a world). The account the game was
started with is added by itself; add others by signing in with Microsoft (a code to enter on Microsoft's own page, so
Orbit never sees your password), as offline names, or from other launchers. Orbit only reads a launcher's accounts
when you choose to import them. Sign-in tokens are kept encrypted on your computer and only sent to Microsoft and
Minecraft's services.

### Friends and messages

**Social** has two tabs. **Friends** lists your friends (online or when they were last online), friend requests
you received or sent, and the players you blocked. **Add friend** sends a request by Minecraft name; **Import
Minecraft friends** sends a request to everyone on your Minecraft friend list who uses Orbit (Minecraft 26.2 and
later). When two players ask each other, they are friends right away.

**Messages** are your conversations: text, screenshots (the picture button), cosmetics and emotes
(the send button of a selected item in the Orbit menu, with an **Add** button for your friend, which puts a copy
in their wardrobe with its settings) and world invites. Server addresses in a message (`play.example.net`,
`host:25565`, e4mc links) become a card with the server's icon, description, player count and a **Join**
button. On a multiplayer server, the **Host** button reads **Invite** and has **Invite friends to this server**.

The lock in a conversation's header turns end-to-end encryption on or off for your new messages in it (off at
first). Encrypted messages have a dashed outline: every computer you play on has its own key (in
`Orbit/.social/<your uuid>/device.json`, never uploaded), and each message is encrypted for the computers of you
and your friend only (X25519, HKDF-SHA256, AES-256-GCM), so Orbit Cloud stores only what it cannot read, and a
computer added later cannot read it. Messages without encryption are sent as they are (over HTTPS) and any of
your computers can read them. Orbit Cloud deletes a message 30 days after your friend saw it; your conversations
are kept on your computer.

New messages, friend requests and invites pop up in the bottom right corner: a message with your friend's head and
name over the message, a world invite with the world's icon, name and how many players are on it, a friend request
with your friend's head. Click one to open the conversation, or **Play** on an invite to join. Orbit tells you when a friend comes online (turn it off with **Friends coming online**). Messages arrive within a
moment: from launch on, Orbit keeps a request open on Orbit Cloud that answers as soon
as something new arrives for you (it also keeps you shown as online to your friends).

Everything in Social works from the keyboard: Tab and the arrow keys move between buttons, conversations and
cards, Enter presses them, and typing writes your message, which Enter sends (Shift+Enter starts a new line; the box grows with it). Alt+Up and Alt+Down open the
conversation above or below, Page Up and Page Down scroll it, and Ctrl+Tab switches between Messages and Friends.
In the Orbit menu, Ctrl+F searches, the arrow keys move between tiles (the one you are on is selected), Enter
equips or takes off a cosmetic (or plays, wears or claims the item), and on the emote wheel Enter puts the selected
emote in a slot and Delete empties it.

Your own messages can be edited and deleted: point at one and use the pencil or the bin. An edited message shows
*edited* next to its bubble, and Escape stops editing. A deleted message turns into a grey *this message has been
deleted* bubble, for your friend as well. Orbit Cloud keeps the edit in place of the old message and forgets a
deleted one's content, so every computer shows it so, also one you start playing on later.

**Chat components.** In a world, the pop-out button in a conversation's header adds the conversation to the HUD as a
**Chat** component: placed, scaled, linked, layered and kept in HUD profiles like any other (its width and height are
in its settings). While you play, it shows on the screen and, with **Auto-hide**, goes away 30 seconds after the last
message. With the chat or the pause menu open, you can move it by its title bar, scale it from its bottom right
corner, scroll it and click its message box to type (Enter sends, Escape goes back to the game). Encrypted messages
have the dashed outline there too; screenshots, cosmetics and invites show as a grey *sent a screenshot* (and so on):
open the conversation in Social to see them. **–** hides it until the next message or until you click it: over the
pause menu, hidden ones show see-through, and a click on the title bar brings one back. **×** removes it. A
conversation with a chat component gets no popups.

**Parties.** In a conversation (with a friend, or a group chat), the party button starts a party, or joins the
one someone started there (it shows green, and you get a notification when one starts). Starting one sends an
invitation in the chat, with **Join** while the party is on (not again when the last message already is one). You are in one party at a time, and parties have no
leader: everyone leaves by themselves, and a member whose game has been closed for two minutes leaves too (they
join again when they come back). Party members have a party icon beside their name (in a group, even for a party
you are not in), conversations with a party going have the party icon in the list (green for yours) and stars
rising behind their messages, in the conversation's colour. While you are in a party, a line at the top of every
menu says who with ("In a party in Builders - Alex, Steve", or in grey "No one in party"); it steps aside while
the mouse is on it. While in a
party, your game shares your health, hunger, server and so on with the other members only (the party button's
tooltip lists them, and the **Party** HUD component shows them).

**Playing together: votes.** In a party, joining a server or opening a singleplayer world asks first: **Join
alone**, or **With party**. With the party, the other members get a notification ("Ninnn would like to join
Hypixel - 13s remaining") with **Join - 1/3** and **Opt out**, while you wait. Each Join counts one more; Opt out
leaves the member out of the count. When everyone still counted has joined, or after 15 seconds, everyone who
pressed Join goes there at the same time (members who did not answer stay where they are). A singleplayer world
is opened and put online first (with [e4mc](https://modrinth.com/mod/e4mc); without it, only **Join alone** is
possible), and the others join once it is online. To join a member who plays elsewhere, use **Join** in their
menu in the group's member list, or the play button beside the party button in a friend's chat. **Shift + the social key** (J) presses the newest
notification's button (Join, Accept...) without freeing the mouse.

**Parties on Hypixel.** Hypixel has its own parties; Orbit drives them for you. Whoever started the vote that
brought the party leads Hypixel's party: once the others are there, a popup offers them **Invite** (`/p invite`
for each), and the others' games offer **Accept** (`/p accept`). Leaving the Orbit party leaves Hypixel's
(`/p leave`; its leader first hands it to another member with `/p promote`, or ends it with `/p disband` when
alone). Popups are clicked with a screen open (press T for the chat),
or with Shift + J. Commands go one at a time, a little over a second apart. In Settings → Advanced, **Automatic
server party commands** (risky, with a warning) sends the invites and accepts without a click; around each
command Orbit sends by itself, the game ignores your actions (moving, attacking, using...) for 0.1 seconds
before and after.

**Group members.** The **⋯** beside a member in a group's member list opens what can be done with them: join
them (a party member playing elsewhere), see their page, make them group leader or remove them from the group
(when you lead it), add or remove them as a friend, block or unblock them.

**What friends do.** Under an online friend's name, instead of "Online", is what they do, as their Discord
status says: "Playing on mc.hypixel.net", "On the main menu", "Changing cosmetics"... In their conversation and
in the friends list it is followed by the game they play: "Playing on mc.hypixel.net · Minecraft Fabric 1.21.10".
Turn off **Share what you're doing** in the settings to show as online only.

**Social notifications** are coloured by what they are about: messages and friend requests in red, the party in
green, a friend coming online in gold, and invitations to a world in blue; each is as wide as its text needs.

**Messages from Orbit.** The Orbit team can send a message to every player (text, and a picture). It shows as a
conversation with **Orbit**, with the Orbit icon, and pops up when it is new. You cannot answer it, and it
disappears if the team takes it back.

An Orbit Cloud ban keeps your friends and messages; it only limits sharing: no cosmetics with a feature ban, no
cosmetics or screenshots with a complete ban. The game learns of a ban, and of its end, within seconds.

**Group chats.** The **+** at the top of Social makes a group with friends you pick (up to 10 members). Its name is
its members' names until it gets one, and its picture their heads until it gets a screenshot. In the chat, others'
messages show their head and name; the header says how many members are online. The members button opens the member
list on the right. The player who made the group leads it: they add friends, remove members, pass the lead on, and
set the name, colour and picture (the pencil). Group messages are not end-to-end encrypted.

Each conversation is tinted with a colour: a friend's statistics page colour, or the group's own. Colours can be
picked from the swatches or typed as a hex code (`#3A9D4A`). The settings' top right corner has buttons for the
website, GitHub and Discord.

Blocking a player removes them from your friends; they can no longer send you requests or messages, and their
cosmetics are hidden for you (unblock them in the Friends tab).

### Hosting a world

**Host** opens a world for your friends. From the title screen it lists your worlds; pick one and it opens. In a
singleplayer world, choose the game mode for players who join and whether they may use commands, then **Start
hosting**. Orbit uses [e4mc](https://modrinth.com/mod/e4mc), an optional free mod that puts LAN worlds online
without opening ports: install it next to Orbit. Once the world is online, its address shows (copy it) and
**Invite friends** sends it to the friends you pick, as a card with a Join button. The host window also lists who
is in the world and changes the difficulty. Minecraft 26.1 cannot close a world to others again: leave the world to
stop hosting there.

### Multiplayer tabs

Minecraft's Multiplayer screen gets three tabs: **Favorites** (Minecraft's own server list), **Friends** (the
worlds your friends host right now, shared through Orbit Cloud while they host) and **Recommended** (popular
servers Orbit Cloud lists, most players first). Join with **Join Server** or a double click. On Recommended,
**Add to Favorites** puts the selected server into Minecraft's list (the Favorites tab); a star marks the ones
already there.

### Players menu and reports

The pause screen's player button lists the Orbit players on the server. **Hide** stops showing a player's
cosmetics (on your screen only, remembered); **Report** sends the player and what they wear to the Orbit Cloud
moderators.

### Discord

While Discord runs on your computer, your Discord profile shows "Orbit Mod - 26.3" and what you're doing: playing
on a server (its address), in singleplayer, hosting a world, in the main menu, chatting to friends, changing
cosmetics or settings, or looking at screenshots. Under it is the game you play: "Minecraft Fabric 1.21.10". Turn it
off with **Discord status** in the settings.

### Orbit Cloud

Orbit connects to Orbit Cloud when the game starts and stays connected while it runs (for friends, messages and
statistics), signing in with your Minecraft account (through Mojang's session check; your access token never
leaves the game). On every multiplayer server (and worlds opened to LAN), it also uploads the cosmetics and emote
files you use that Orbit Cloud does not have yet, and publishes what you wear and which emote you play.
It asks what the other players in the tab list wear every 2 seconds (every 10 seconds while none of them uses
Orbit, and right away when the tab list changes). Downloaded files are checked against their SHA-256, cached in
`Orbit/.cache`, and validated like your own.

Leaving a server keeps the Orbit Cloud session for 10 seconds, so moving between the servers of a network
(BungeeCord, Velocity) does not sign in again. You are told when a cosmetic you equip becomes visible to others,
not about what you already wear when you join. If Orbit Cloud cannot be reached, you are told once; not again until
a connection works or the game restarts.

Orbit Cloud moderators can:

* **Block** an item: it is deleted and the same file can never be uploaded or worn again.
* **Feature ban** a player: they cannot upload, and only Featured Catalog items they wear are shared.
  Players reported by 6 different players in a week get a feature ban for a week automatically.
* **Completely ban** a player: nothing they wear is shared.

Uploaded cosmetics and emotes are only a cache that lets other players download them: items nobody wore or
downloaded for 24 hours are deleted from Orbit Cloud and uploaded again the next time someone wears them. The
Featured Catalog is kept separately and is not affected.

### Updates

When Minecraft starts, Orbit asks Orbit Cloud whether a newer Orbit exists for your Minecraft version.
If one does, a small window opens while Minecraft waits: **Update** downloads it, puts it into your mods folder,
removes the old jar and closes Minecraft (start it again to play with the new version); **Not now**, or no
answer within 10 seconds, lets Minecraft load as usual. Doing anything in the window (a click, dragging it, a key)
stops the countdown: Minecraft then waits for your answer. Enter updates, Escape is Not now. The window looks like
Orbit's menus, in Minecraft's font. Updates are signed: Orbit only installs a jar signed
with the Orbit release key, whatever the server sends. When Orbit Cloud needs a newer version than yours (its
data changed), it refuses to share cosmetics until you update, and says so in game. Turn the check off with
**Check for updates** in Orbit's settings (only in the build from orbitcosmetics.dev: the ones from mod sites do not
update themselves and have no such setting).

When the update is optional (your version still works with Orbit Cloud), Minecraft loads straight away, and the
update is offered in the game instead: a download arrow next to **Settings** in the Orbit menu, an **Update Orbit**
row in the settings, and a prompt on the title screen (once per start; tick **Don't show this again** to stop it
for that version). **Update** runs the same signed download in the background; the new version is used the next
time Minecraft starts. While the game runs, Orbit Cloud tells the game as soon as a new version is out (through the
connection that brings messages), and you get a notification. Only a required update (Orbit Cloud needs a newer version) still asks before Minecraft
loads.

Mod sites (Modrinth, CurseForge) do not allow mods that update themselves, so every Fabric build also makes a
`-store` jar without the update check: it has no update code at all (the build checks this), and those sites
update it instead. Without a full Java (some Linux "headless" Java packages lack the
window libraries) the window cannot open and Minecraft just loads.

### Settings

The gear in the Orbit menu (also the **Configure** button of Orbit in Mod Menu's mod list, or in Forge's): what is drawn (your cosmetics, other players', first-person arms, animations,
other players' emotes), the player on the title and pause screens, nameplate icons, Orbit Cloud, render and
animation distances, the download cache, and, at the very bottom of Advanced, something just for fun.

Other mods built on the Orbit Settings API show their settings in the same screen: the mod's name in the top left
corner opens a list of them, and Mod Menu's (or Forge's) **Configure** button opens them too.

### Orbit's data folder

What is the same for every Minecraft instance of your computer user is kept outside the instances, in a
`gg.orbit.mod` folder (like Essential's `gg.essential.mod`): `%APPDATA%\gg.orbit.mod` on Windows,
`~/Library/Application Support/gg.orbit.mod` on macOS, `~/.local/share/gg.orbit.mod` on Linux (a Flatpak launcher
keeps it in its own data folder, such as `~/.var/app/<launcher>/data/gg.orbit.mod`):

* `settings.json`: update checks, the terms you accepted, Discord, the joke coins.
* `accounts.json` and `accounts.key`: your accounts, with their sign-in tokens encrypted, and the key they are
  encrypted with. Don't share them.
* `ffmpeg/`: ffmpeg, when Orbit downloaded it.
* `accounts/<uuid>/`: your key for end-to-end encrypted messages (so every instance reads them), and a copy of what
  Orbit Cloud keeps for the account: your page's colour, description, pronouns and outfit, and the players whose
  cosmetics you hide. Orbit Cloud has the final say; changes made while it cannot be reached are sent when it can.
* `logs/`: Orbit's own log, `latest.log` for the game running and the 9 before it compressed (`.log.gz`).

The rest of the settings stay with each instance, in `config/orbit_cosmetic.json`.

## Cosmetics and emotes

### The Orbit menu

Open it with **B**, or with **Wardrobe** in Orbit's buttons on the title and pause screens (see above).

* **User Catalog**: only your own cosmetics and emotes (not the claimed featured ones).
* **Featured Catalog**: cosmetics, emotes and bundles picked by the Orbit moderators. **Claim** adds them to
  your catalog for free: claimed cosmetics are equipped, claimed emotes go on your emote wheel. Claimed items are
  kept exactly as Orbit Cloud has them (in `Orbit/.featured`, marked with a star) and are never uploaded.
  The pencil button makes an editable copy in `Orbit/Cosmetics` or `Orbit/Emotes`, one of your own items that you
  can change; the claimed one stays. Every featured item has its tile colours: chosen by the moderators, or else its
  rarity, which grows with its size (grey, green, blue, purple, gold, then red for the biggest; emotes get a random
  one). Feature+ items are shown four times as large, spread out among the others; bundles (several items
  claimed together) take two whole rows in their own section: the player wearing the bundle (playing its emotes in
  turn) on the left, the list of its items on the right. The filter shows everything, only cosmetics, only
  emotes or only bundles.
* **Wardrobe**: everything you can wear.
  * **All Items**: your own cosmetics and emotes and the ones you claimed. Click one to see it on you on the right;
    double-click (or **Equip**) to wear it. Unequipping takes it off the preview too; clicking the background
    deselects. **Animations** opens its animation and physics settings.
  * **Head, Arms, Legs, Body**: your cosmetics (claimed ones included) by the body part they sit on.
  * **Skins**: the skins in `Orbit/Skins` (`name_classic.png`, or `name_slim.png` for slim arms) and the capes
    your Minecraft account owns. **Wear** shows it on you at once and puts it on your Minecraft account too, right
    away. After a change, the next skin change waits until a minute has passed (capes have their own minute);
    changes made meanwhile wait, and only the last one is sent. Other Orbit
    players see a skin as soon as Mojang has accepted it, and at once for a skin you wore before; capes always at
    once. Mojang checks every skin, so a skin it refuses is never shown to anyone. **+** adds PNG files you
    choose (or drag them onto the screen): skins and Orbit capes, told apart by their picture. For each skin you pick
    **Classic** or **Slim** arms (the ones the picture looks like are suggested; old 64x32 skins are classic). The arrow next to it
    saves your current Minecraft skin into `Orbit/Skins`. Skins and Minecraft capes are not featured items: a feature
    ban does not limit them.
  * **Orbit capes** (in Skins): capes of your own, in `Orbit/Capes` (PNG, 64x32 or the same shape up to 512x256; the
    elytra too if it is drawn). Orbit players see yours instead of your Minecraft cape, which everyone else still
    sees: wear one of each (the Minecraft cape worn is outlined green, the Orbit cape red). They are shared like
    cosmetics: only the pixels, and only on servers and with your party, with the same size limit, reports and bans. Players with an Orbit
    older than 2.4.5 see a stiff cape on your back.
  * **Outfits**: saved looks (cosmetics with their textures, skin and capes). **+** keeps what you wear as a new
    outfit; select one to rename it, **Wear** it, or replace it with what you wear now.
* **Alternate textures**: hover a cosmetic that has several styles (also in the Featured Catalog) and pick one with
  the colour buttons on the left of its tile. Other players see the style you chose; a style picked in the catalog
  is kept when you claim it.
* **Emotes**: your emotes and the emote wheel editor.
* **The player on the right** wears what you have on plus the selection; drag it to turn it. Hovering one of its
  cosmetics turns it white, and clicking it selects that cosmetic (shown red), as if you had clicked its tile.
* While a player plays an emote, they are drawn with the vanilla player model (and vanilla cape), so emotes also
  work with model packs such as Fresh Animations (cosmetics follow that body during the emote). The players in
  Orbit's menus and on the title and pause screens always use the vanilla model.
* The skin's outer layer (hat, jacket, sleeves, trouser legs) would poke through cosmetics that sit close to the
  body, so the pixels of it that a cosmetic covers (and the ones right next to them, for small gaps such as the
  back of a cap) are painted onto the skin underneath while it is worn, everywhere (first person too). Each
  cosmetic is measured once on the standing pose: a moving part is measured where it rests.
* Your name and the settings button are at the bottom of the sidebar; the folder button opens the Orbit folder.

The coloured square on a cosmetic shows where it stands; hover it for details. An emote's icon uses the same
colours: grey when it is on no wheel, green when only you see it played, blue when Orbit players on the server see
it, yellow when it is not shared.

| Colour | Meaning |
|---|---|
| Grey | Not equipped |
| Green | Equipped, only you see it here (singleplayer, or not uploaded yet) |
| Blue | Equipped and shared: every Orbit player on this server sees it |
| Yellow | Equipped, but not shared: you are banned, it was blocked, or it is too large |
| Red | The file has errors |

A gold star marks items claimed from the Featured Catalog (grey once Orbit Cloud no longer features it). They are kept apart from your own cosmetics and emotes,
even when a file of yours is the same. A claimed copy only counts as featured while Orbit Cloud features that exact
file: once it is unfeatured, or the copy was changed, it is treated (and shared) like your own items. When the
catalog has another version of it under the same name (or your copy was changed), a blue arrow replaces the star
and **Update** puts the catalog's version back in place, still equipped.

### The Orbit folder

```
<minecraft instance>/Orbit/
├── Cosmetics/
│   ├── cool_wings/
│   │   ├── cool_wings.bbmodel
│   │   └── cool_wings.json     the cosmetic's settings (optional)
│   └── top_hat/
│       └── top_hat.bbmodel
├── Emotes/
│   └── big_wave/
│       ├── big_wave.bbmodel
│       └── big_wave.json       its settings: Standard or Mobile, particles
├── .featured/                   items claimed from the Featured Catalog (Cosmetics/, Emotes/), kept unchanged
└── orbit-state.json             what you equipped, your outfits and emote wheels
```

Each cosmetic and each emote has its own folder, and the folder's name is its name (`cool_wings` shows as
"cool wings"). A `.bbmodel` saved straight into `Cosmetics/` or `Emotes/` is moved into a folder of its own.
Files dropped onto the Orbit menu are copied in (onto the Emotes section: into `Emotes/`). Orbit watches these folders: files you add, change or delete
show up right away, without a restart.

### Making a cosmetic

Click **+** in the menu (in any section but Emotes). Orbit makes a new cosmetic from a template straight in your
folder, `Orbit/Cosmetics/new_cosmetic/new_cosmetic.bbmodel` (with a short `HOW_TO.txt`), and opens the folder: it is
already in your User Catalog, so just edit it (and rename the folder and file to name it). The template contains:

* `REFERENCE_PLAYER`: a locked player body for orientation. It is never rendered.
* `HEAD`, `BODY`, `LEFT_ARM`, `RIGHT_ARM`, `LEFT_LEG`, `RIGHT_LEG`: put your geometry inside these.
* `example_top_hat` under `HEAD`, with Export turned off so the template itself renders nothing.
* An example `idle` animation and a blank `cosmetic_texture.png`.

Geometry outside the anchor groups follows only the player's position: it keeps its direction in the world when the
player turns (a planet circling the player). Put it in a group named `ROTATION` to have it turn with the player's body
too (an emote's props always do). A group animated with Blockbench's **Rotate in global space** ignores its parent
groups' turns while the animation plays (a planet's ring keeps its tilt while the planet spins).

A texture named `player` or `skin` (any case, with or without `.png`) is drawn with the skin of whoever wears it, on
every kind of cosmetic: map faces onto it like a skin to show the player's own skin on your model (an extra arm with
the wearer's arm). Whatever the file has painted on it (a Figura model's `Skin.png` often holds its maker's skin) only
shows while the wearer's skin is not known.

Textures can stay as PNG files next to the model (or in a folder inside its folder), found by the path Blockbench
saved or by the texture's name. A PNG changed after the model was last saved is used instead of the copy saved in
the model, so a texture can be edited in any image editor without opening Blockbench; saving the model in Blockbench
again makes its own copy count. Orbit reloads the cosmetic as soon as the file changes, and other players get the
texture as it is used.

The **+** button in the Orbit menu writes a Blockbench template to start from.

### Hiding the player's parts

Any cosmetic can hide parts of the player and draw its own in their place: a pirate arm instead of your arm, a robot
head, or a whole new body. It works in the world, in menus, in first person (a hidden arm is drawn by the cosmetic as
your hand), during emotes, and with model mods such as Entity Model Features and Fresh Animations.

The cosmetic's **Settings** → **Player** tab has a **Hide** switch for each of the six parts, the **player size**
(0.75× to 1.5×; only the look: the hitbox and the camera stay as they are) and **Cape movement**: how far the wearer's
cape swings, from 100% (as in Minecraft) down to 0% (it hangs still), so it does not clip into a backpack. They are
saved in its settings file:

```json
"player": { "hide": { "RIGHT_ARM": true }, "scale": 1.5, "cape_movement": 0.2 }
```

**Slim and classic arms**, in the same tab: a part can show only on players with slim (Alex) or only with classic
(Steve) arms. A group whose name starts or ends with `SLIM` or `CLASSIC` (`RIGHT_ARM_SLIM`) is one by itself; any other
group or element can be added by hand. The list above them chooses the arms the player on the left has. Saved as
`"arms": {"<group key>": {"part", "show": "slim"|"classic"|"always"}}`.

* A part can only be hidden when the cosmetic draws something where the player's own part is (its group, with
  something in it near the part). Otherwise the player's own part shows. Every Orbit player checks this themselves,
  so a cosmetic can never make a player invisible.
* When a part is hidden, its group's origin is the joint the part turns around: move it to make the part turn
  somewhere else (an arm from higher up). Held items and armor follow the part.
* Groups inside a part's group go with that part: extra arms or legs, a tail, wings (map them onto a `PLAYER`
  texture to give them the wearer's skin).
* The player-shaped button next to **+** in the menu makes a **player model** template
  (`Orbit/Cosmetics/new_player_model/`): the six parts of the player in their groups, mapped onto an empty `PLAYER`
  texture so it looks exactly like you until you change it, hiding all six parts. Each part has its second skin layer
  (`head_layer`...), and the arms are there twice, in `RIGHT_ARM_CLASSIC` and `RIGHT_ARM_SLIM` (hidden in Blockbench:
  click its eye), so the model fits both kinds of skins. A Figura avatar becomes one cosmetic this way.
* Several cosmetics can hide parts at once; the player's size is the one of the last cosmetic equipped that changes
  it. The cape moves as little as the worn cosmetic that limits it most.

### The editor

Select a cosmetic and click **Settings**. Every tab (**Animations**, **Velocity**, **Particles**, **Armor**,
**Player** and **Names**) has the same layout: a player wearing the cosmetic on the left, the settings in one list on
the right. Drag the player to turn it and scroll over it to zoom in (then drag up and down to move the view); the
sliders under it make it move. **Wiki**, at the bottom right, opens this tab's part of the creator guide, and **Edit
file** the settings file. An emote has the tabs **Particles** and **Textures**.

### Names

The **Names** tab lists the groups and textures that do something because of their name, under what they do: follow the
head, turn with the player (`ROTATION`), show the wearer's skin (`SKIN`), armor textures, Figura pivots, slim and
classic parts... The list next to each gives it another role (or none), **Rename...** any name, and **Rename a
group...** gives a role to a group that has none. This changes the `.bbmodel` file itself: if it is open in Blockbench,
open it again there before going on, or saving it puts the old names back.

### Animations

Animations are named after the states of Figura's EZAnims script, so Figura models work as they are:

* **States:** `idle`, `walk`, `walkback`, `sprint`, `jumpup`, `jumpdown`, `walkjumpup`, `walkjumpdown`, `sprintjumpup`,
  `sprintjumpdown`, `fall`, `crouch`, `crouchwalk`, `crouchwalkback`, `crouchjumpup`, `crouchjumpdown`, `crouchfall`,
  `elytra`, `elytradown`, `fly`, `flywalk`, `flywalkback`, `flysprint`, `flyup`, `flydown`, `swim`, `crawl`,
  `crawlstill`, `water`, `waterwalk`, `waterwalkback`, `waterup`, `waterdown`, `watercrouch`, `watercrouchwalk`,
  `watercrouchwalkback`, `watercrouchup`, `watercrouchdown`, `climb`, `climbstill`, `climbdown`, `climbcrouch`,
  `climbcrouchwalk`, `sit`, `sitmove`, `sitmoveback`, `sitjumpup`, `sitjumpdown`, `sitpass`, `trident`, `sleep`,
  `hurt` and `death`.
* **Fallbacks:** when a state has no animation, a more general one plays, as in EZAnims: `sprint` plays `walk`,
  `crouchwalkback` plays `crouchwalk` then `crouch` then `idle`, an elytra flight plays `fly` before `walk`, and so
  on (`AnimationTrigger`).
* **Hand actions** play on top of the states, each for the right (`R`) and left (`L`) hand as seen on the model:
  `attackR`, `mineR`, `holdR`, `eatR`, `drinkR`, `blockR`, `bowR`, `loadR`, `crossR`, `spearR`, `spyglassR`,
  `hornR` and `brushR` (and the same with `L`).
* **Extras:** `always`, and `random` (once at random moments).

Names are not case sensitive, a number after the name (`walk2`) is fine, and `animation.x.walk` works too. Orbit's
older names (`IDLE`, `SNEAK`, `BACKWARDS`, `JUMP`, `DAMAGE`, `ATTACK`, `MINE`…) still work. Other animations start as
*Never* and can be assigned by hand, from a list of every state. `hurt` plays once each time the player is hurt,
`attackR`/`attackL` once each time they hit a creature or player (a swing that hurts something), and `mineR` while
they break a block; everything is worked out by each Orbit player's game from what the game shares, so every player
sees the same.

**Smooth animations** (in the settings, on by default) fades one animation into the next when they follow each
other (walking, then standing, then jumping...), over a quarter of a second, instead of jumping straight to the
new pose, so parts don't snap or clip through each other.

| Setting | Meaning |
|---|---|
| Plays | The player state that triggers it, or *Always*, *Random* or *Never* |
| Mode | *Loop*; *Once* (then back to the default pose); *Hold* (stay on the last frame) |
| Min / Max wait | For *Random*: the pause between plays is a random time in this range (0 to 120 s) |
| Speed | 0.1x to 4x |
| Priority | When animations move the same part, the higher priority wins; equal priorities add up |
| Interrupt | While playing, pauses this cosmetic's lower-priority animations |

*Random* animations are scheduled from the game time every client shares and a seed made from the player,
the cosmetic and the animation, so every player sees them start at the same moment.

**Velocity** makes parts react to how the wearer moves (a cape that lifts while running, a tail that swings
when turning). Pick a group, then set any of position X/Y/Z and rotation X/Y/Z: what it moves with
(*Forward*, *Sideways*, *Vertical*, *Any speed*, *Turning*), the strength, the minimum and maximum and the
resistance (0 reacts instantly; close to 1 settles smoothly). A minimum of 0 keeps a part from going the other way,
like a chest lid that opens but never sinks into the chest. Up to 32 parts per cosmetic. A player on the left shows
it live: set its speed forward, sideways and up under it, and the background moves to show how fast it goes.
**When** sets when the part moves: always, only while the wearer does one of some actions (standing still, walking, sprinting, crouching, in the air, flying, gliding, swimming, in water, crawling, climbing, riding, sleeping or Riptide), or except while
they do (wings that only spread when gliding). A part that does not play eases back to rest at its resistance. Saved
as `"when": {"<group key>": {"part", "mode": "only"|"except", "actions": ["gliding", ...]}}`. Emitters have the same
setting (`"when"` in their particle entry): contrails only while gliding. Every client works the actions out from what
it sees the wearer do, so everyone sees the same (emote particles: only on your own game for now).

**Copy to...** gives another group the same settings (pick it, then come back to pick the next); the Particles
editor and each armor part have the same button.

**Avoid blocks**, under the axes, keeps a part out of blocks, turning it about its pivot up to the angle set: a tail
lies on the floor, wings fold along a wall, a tendril slides around a corner like a rope. The part keeps a turn on top
of its animation from frame to frame: when a block comes into the corners of its cubes, the turn grows from where it
is by the smallest angle that takes them out (only if that leaves it less deep in blocks, so in a tight space it stays
still); when it is clear, it eases back toward the animation only as far as stays clear, resting against what it
touches and sliding along it. Turns change smoothly (at most 720° a second) and in the frame they are drawn, so the
animation still plays as well as it can and nothing clips, even running along a wall. The whole part is checked, groups inside it included, so for a stiff chain (a tendril made of
segments) setting it on the first group is enough; groups inside can avoid blocks too, to curl along what they touch.
The deepest parts are solved first: in a chain the tip turns, and the groups before it only as much as the tip could
not. Hidden armor parts are not checked. Only players within 32 blocks are checked.

**Chain**, under it, gives the part's movement to every group inside it too, so a tail made of segments curls
instead of turning in one piece: **Share it out** divides the settings along the chain (with 5 segments each turns a
fifth as much, so the tip ends where it would alone, along a curve), **Each as much** gives every group the full
settings (a chain curls further the more segments it has). Avoid blocks then applies to each group, up to its angle.
**Follow delay** (up to half a second) makes each group react that much later than the group it is in, so the
movement runs down the chain like a wave. A group inside with movement settings of its own keeps them. Saved as
`"inside": {"<group key>": {"part", "mode": "split" or "each", "delay": ticks}}`.

**Ragdoll**, the fourth Chain choice, makes the part and the groups inside it hang from each other like a rope: they
fall, swing when the wearer moves, spring back toward their (animated) pose and slide around blocks at once, frame by
frame instead of bending step by step. No skeleton is needed: the groups are the bones, each turning at its pivot to
point at the next group's pivot (the last one along its own cubes). **Spring** (0 loose, 1 holds its shape),
**Gravity** (0 to 2) and **Damping** set how it behaves; the part's own axes still move it. Simulated for players
within 32 blocks, not in menus. Saved as `{"part", "mode": "ragdoll", "stiffness", "gravity", "damping"}` in
`"inside"`.

### Particles

Any group of a cosmetic or emote can emit particles: in the cosmetic's **Particles** tab (an emote's **Settings**),
click **Add emitter** and choose a group, up to 16. Particles appear where the group is, so animating the group moves
where they appear, and the group's size sets how many: at its normal size it emits normally, scaled down it emits
less and less often, and at size 0 it stops. An empty group works well as an emitter. Once they appear, particles
live in the world on their own, so a moving player leaves a trail. Every Orbit player sees them; each game
simulates them itself. At most 20 particles per player at a time.

A particle is a flat square, always facing you, showing one texture of the model (every texture in the file can be
used, not only the ones faces use). A new emitter uses the first texture with "particle" in its name, else the
first one. With alternate textures, a particle drawn with `particle_t1` uses `particle_t2` in the second style, and
so on. An animated texture (set in the Animations tab) plays in each particle from its first frame as the particle
ages, looping; **Life = animation** sets the life to the animation's length, so each particle plays it exactly once.

**Edit** shows a player wearing the cosmetic (or playing the emote) on the left, so you see the particles change as
you edit them. The settings are in two parts.

**Look:**

| Setting | Meaning |
|---|---|
| Texture, Particles, Glow | Which texture, whether the emitter is on, and drawn at full brightness |
| Opacity, Lifetime, Fade out | How see-through, how long it lives, and how long it takes to fade at the end |
| Start size / End size | A particle grows or shrinks from one to the other over its life (pixels, 16 to a block) |
| Rotation | Each particle starts turned by a random angle, up to this far either way (degrees) |
| Spin min / max | How fast it turns on itself: each particle picks a speed in between (degrees per second; negative turns the other way) |
| Wait min / max | A new particle comes after a random wait in between (ticks; 20 is a second) |

**Motion** (X / Y / Z each, relative to the player when the particle appears; Blockbench axes: X to the side, Y up,
Z to the back):

| Setting | Meaning |
|---|---|
| Offset | Particles appear up to this far from the group either way, at random (pixels) |
| Speed | How it moves, in blocks per second |
| Turn | How fast its direction turns, like steering a car: moving forward while turning around Y goes in a circle |
| Speed change, Turn change | How much the speeds and turns change every second (negative slows down, then reverses) |

### Armor parts

Any group can be an armor part, as in Figura models: it (and every group inside it) only shows while the wearer
wears something in its slot (helmet, chestplate, leggings, boots, or elytra), and is drawn with the texture named for
what they wear. In game, open the cosmetic's **Armor** tab, click **Add armor part** and choose a group (up to 64),
or a single element (cube or mesh, marked ▪ under its group): then only that element is armor, and it moves with its
group, so armor pieces need no groups of their own (extra groups inside a chain would move on their own);
groups named like Figura's (`HelmetPivot`, `LeftBootPivot`, `elytra`...) get the right slot at once. Each part can
also hide Minecraft's own piece in its slot (**Hide own**). The player next to the list wears a test outfit (any
material, including copper and any modded material the cosmetic has a texture for, a leather dye, a trim, enchanted
or not) so you can check the textures without the armor: **All** sets the four slots at once, and **Helmet**,
**Chestplate**, **Leggings** and **Boots** each on its own, for a cosmetic that looks different in every slot.

* Textures: `armor_<material>` or `<material>_armor` (any case: `armor_diamond`, `gold_armor`, `armor_copper`,
  `armor_chainmail`, `armor_turtle`..., as the game names the material; modded armor uses its own material's name;
  Minecraft's own file names such as `diamond_layer_1` work too), with `armor_default` for armor no texture is
  named for. A part with none of them keeps its own textures. Every face
  of the part is drawn with that texture, so map the parts onto the same layout in each.
* Elytra parts are drawn with a texture named `elytra`. A chestplate part hides while an elytra is worn, and the
  other way round.
* Dyed leather tints the part with its colour; then `armor_leather_overlay` (if there is one) is drawn over it
  untinted, as Minecraft does. Enchanted armor shimmers.
* Armor trims: a texture named `trim_<pattern>` (or `<pattern>_trim`), with the pattern as the game names it
  (`trim_sentry`, `trim_coast`, `trim_wayfinder`, a modded pattern's name), is drawn over the part, tinted with the
  colour of the trim's material, as Minecraft colours its grey trim textures. `trim_<pattern>_<material>`
  (`trim_sentry_gold`) is drawn as painted for that material. A trim with a pattern no texture is named for uses the
  first trim texture of the model.

### Figura pivots

Groups named like Figura's pivots move what Minecraft draws for the wearer to where the group is, with its animation
and physics, so Figura models work as they are. As in Figura, a name counts when it starts with the pivot's name
(`RIGHT_ITEM_PIVOT2`), in any case and with or without underscores (`RightItemPivot`).

| Group | What is drawn there |
|---|---|
| `RIGHT_ITEM_PIVOT`, `LEFT_ITEM_PIVOT` | Held items, at every such group (an item in each of several hands) |
| `RIGHT_SPYGLASS_PIVOT`, `LEFT_SPYGLASS_PIVOT` | A spyglass held to the eye |
| `HELMET_PIVOT` | The helmet, from the bottom middle of the head |
| `CHESTPLATE_PIVOT` | The chestplate's body, from the top middle of the body |
| `RIGHT_SHOULDER_PIVOT`, `LEFT_SHOULDER_PIVOT` | The chestplate's arms, from the top middle of each arm |
| `LEGGINGS_PIVOT` | The leggings' waist, from the bottom middle of the body |
| `RIGHT_LEGGING_PIVOT`, `LEFT_LEGGING_PIVOT` | The leggings' legs, from the top middle of each leg |
| `RIGHT_BOOT_PIVOT`, `LEFT_BOOT_PIVOT` | The boots, from the bottom middle of each leg |
| `RIGHT_ELYTRA_PIVOT`, `LEFT_ELYTRA_PIVOT` | The elytra's wings, hanging from the top middle of the body |
| `Cape` | Not a pivot: the group swings like Minecraft's cape, on top of its own animation |

Put a pivot where that point is on a player standing (Figura's player template has them all), and turn it to turn
the piece. Armor and wings use the first pivot of their kind, in the order the cosmetics are worn.

### The settings file

Each cosmetic's settings are stored in a JSON file with the same name next to the model; Orbit creates it the first
time it reads a cosmetic that has none (emote files get one too). To share a cosmetic exactly as you configured it,
share its folder. You can add details by editing the file (`particles` and `armor` are written by the Particles and
Armor tabs), also in game: **Edit file**, next to a cosmetic's settings tabs and in an emote's settings, opens it in
the config file editor (groups' IDs show their names) and applies it when saved:

```json
{
  "orbitCosmetic": 1,
  "model": "top_hat.bbmodel",
  "name": "Top hat",
  "author": "Your name",
  "description": "A tall hat with a swinging brim.",
  "gradient": ["#3B82F6"],
  "animations": { "idle": { "trigger": "idle", "loop": "LOOP", "speed": 1.0, "priority": 10, "interrupt": false } },
  "physics": { "<group uuid>": { "part": "brim", "rotation_x": { "source": "FORWARD", "strength": 8, "min": 0, "max": 40, "resistance": 0.6 } } },
  "particles": { "<group uuid>": { "part": "particle1", "enabled": true, "texture": "particle", "glow": true, "speedY": 0.5, "lifetime": 2 } },
  "armor": { "<group uuid>": { "part": "chestplate", "slot": "chest", "hide": false } }
}
```

A `"name"` here wins over the folder name. `"gradient"` colours the cosmetic's tile in the Orbit menu: one colour
the tile fades into, or two for the top and the bottom (`"#RRGGBB"` or `"#AARRGGBB"`). An emote's `.json` is the
same kind of file, with `"name"`, `"gradient"`, `"mode"` (`"standard"` or `"mobile"`) and `"particles"`. A
same-named `.json` without the `"orbitCosmetic"` key (such as a geometry file exported by Blockbench) is never
overwritten.

### Emissive textures

A texture whose **Render Mode** is *Emissive* in Blockbench (right-click the texture, Properties) is drawn at full
brightness, in the dark too: glowing eyes, lamps, screens. Each texture has its own render mode, so with alternate
textures set it on every style that should glow (`eyes_t1`, `eyes_t2`...). It works for armor textures, emote props and
particles as well.

### Animated textures

Textures can be animated like Minecraft's `.mcmeta` textures: frames stacked one under the other in the image (a
16x64 image holds four 16x16 frames). Blockbench's animated textures work as they are (their frame time too). In a
cosmetic's **Animations** tab, under its animations, each texture has a row: **Frame width**, **Frame height** (the
whole image: not animated) and **Frame time** in ticks (20 a second). Saved in the settings file as `"textures"`,
by texture name, and sent to other players with what you wear.

### Alternate textures

A cosmetic can have up to five styles (a backpack in several colours, for example). Name its texture
`backpack_t1` and add `backpack_t2` to `backpack_t5`, the same size; faces use the `_t1` texture. Several textures
can change together: `upperwings_t1/_t2` and `lowerwings_t1/_t2` give two styles. Textures without `_t1` never
change. The colour buttons show each style's average colour; the chosen style is saved in `orbit-state.json`
and sent to other players with what you wear.

### Emotes

An emote is one file in a folder of its own (`Orbit/Emotes/big_wave/big_wave.bbmodel`). It has this group tree,
with the player body inside (Export off, so it is only a guide):

```
ROOT             moves the whole player
├── LEFT_LEG
├── RIGHT_LEG
└── UPPERHALF    everything but the legs, bending at the bottom of the body
    ├── BODY
    ├── LEFT_ARM
    ├── RIGHT_ARM
    └── HEAD
```

Animating a group moves that part of the player; parts the emote does not animate keep their normal pose (your
head still follows where you look). Other geometry in the file, such as a prop in a hand, is drawn while the
emote plays. Its animations are known by name:

| Animation | Plays |
|---|---|
| `PLAY` | Once, at the start |
| `LOOP` (or `IDLE`) | Then over and over, until the emote stops, when no state animation plays |
| a player state | While the player is in it (Mobile emotes) |

The player states are those of Figura's EZAnims script, the same as for cosmetics (see Animations above): `idle`,
`walk`, `walkback`, `sprint`, `crouch`, `crouchwalk`, `jumpup`, `jumpdown`, `fall`, `swim`, `crawl`, `elytra`,
`fly`, `climb`, `sit`, `sleep`, `hurt`, `death`, and hand actions such as `attackR`, `mineR`, `eatR`, `blockR` or
`bowR`, with EZAnims' fallbacks (a sprint plays `walk` when there is no `sprint`). Orbit's older `WALKING`,
`SPRINTING` and `BACKWARDS` still work. An emote with state animations can replace every vanilla animation, and is
always *Mobile*. An emote needs `PLAY`, `LOOP` or one of them. Click **+** in the Emotes section for a new emote
from a template, straight in `Orbit/Emotes/new_emote/`, with an example `PLAY` (a wave).

* **Playing**: hold **R** to open the emote wheel, point at an emote and let go of the key. The last emote
  you pointed at stays chosen, so you can let go anywhere. Clicking an emote plays it too.
* **Wheels**: in the Orbit menu's Emotes section, select an emote and click a slot of the wheel (right-click
  empties a slot). The arrows (or the mouse wheel) switch between wheels; **New** adds one (up to 10).
* **Camera**: an emote switches to the third-person view, and back when it ends.
* **Stopping**: *Standard* emotes (the default) stop when you move, jump or crouch. A *Mobile* emote stays on,
  whatever you do, until you select it again or play another Mobile emote. A Standard emote played while a Mobile
  one is on plays on top of it, and the Mobile emote comes back when it ends.
* **Settings**: select an emote and click **Settings** for its particles, its mode (*Standard* or *Mobile*) and
  its animated textures (**Textures**), which play on the emote and on its particles, for every Orbit player.

## Security

All cosmetic and emote files, local or downloaded, are treated as untrusted:

* Models are parsed as data only. Nothing is executed. Molang is a small sandboxed expression evaluator
  without loops or access to anything but the player's animation state.
* Sizes and counts are checked before work proportional to them is done (JSON nesting, elements, groups,
  faces, textures, texture dimensions read from the PNG header before decoding, animations, keyframes,
  expression length).
* Textures referenced by a model are only read from the model's own folder, so a model cannot pull other
  files from your disk into an upload.
* What other players publish is decoded with strict limits; anything malformed is ignored. Orbit never
  downloads from URLs inside models; only data embedded in them is used.

## Building

```
./gradlew build
```

builds a client jar per Minecraft version and loader (and, for Fabric, its `-store` jar without self-updating, for
mod sites). Gradle provisions Java 25 automatically if needed; the code for 1.21 to
1.21.11 is compiled for Java 21 and the code for 1.20.1 for Java 17, the Java those versions run on. One jar covers
1.21.9 and 1.21.10 (`Mod/versions/1.21.10`), one 1.21.6 to 1.21.8 (`Mod/versions/1.21.8`), one 1.21 and 1.21.1
(`Mod/versions/1.21.1`).

Orbit Cloud, the server every Orbit player shares, is private: its code is not part of this repository, and the
mod only talks to the official Orbit Cloud at `api.orbitcosmetics.dev` (development runs can use a local test
server with `-Dorbit.backendUrl=...`, which released games ignore).

Development runs (run directories are under `run/`):

* `./gradlew :Mod:26.4:runClient` (or `:Mod:26.3`, `:Mod:26.1`, `:Mod:26.2`, `:Mod:1.21.11`, `:Mod:1.21.10`, `:Mod:1.21.8`, `:Mod:1.21.1`, `:Mod:1.20.1`,
  `:Mod:1.20.1-forge`, `:Mod:1.21.1-neoforge`).
* `./gradlew :Mod:1.21.11:prodClient` runs the jar players get in a normal game (no development names), with Fabric
  API only and on that version's Java: the way to check a release for an obfuscated Minecraft version.
  `ORBIT_PROD_MINECRAFT=1.21.9 ORBIT_PROD_FABRIC_API=0.134.1+1.21.9 ./gradlew :Mod:1.21.10:prodClient` runs a jar in
  another release it covers.

Versions: `mod_version` in `gradle.properties`.
`./gradlew publishRelease` builds and signs the Fabric jars and hands them to Orbit Cloud, which offers them to
players (the release key never leaves the maintainer's computer). `./gradlew storeRelease` puts the jars for mod sites
(Modrinth, CurseForge: no self-updating; Fabric's `-store` jars, Forge's and NeoForge's) into
`~/orbit-data/releases/<version>-store/`, which Orbit Cloud never offers as an update. Those jars have nothing of the
self-updater: its classes, texts (`assets/orbit_updates`) and menus (reached through `Extras`, a Fabric entrypoint
the store jar drops) are left out, and the build fails if anything in them still names it (`checkStoreJar` in
`Mod/build.gradle`).

Project layout:

```
common/                     Pure Java, shared by every Minecraft version: .bbmodel parser and validation,
                            animation engine and Molang, emotes, the equip encoding
Mod/
  src/                      The client mod: libraries, Orbit menu, emotes, rendering, Orbit Cloud
  versions/<version>/        One Gradle project per Minecraft version (made by Stonecutter): its
                            gradle.properties and the few classes that differ between versions
                            (compat/Compat, compat/PreviewRenderer)
  versions/1.20.1-forge/     Forge 1.20.1: its entry, its OrbitPlatform, mods.toml (it also takes
                            versions/1.20.1's classes)
  versions/1.21.1-neoforge/  NeoForge 1.21.1, the same way (with versions/1.21.1's classes)
  build.gradle              The build shared by every version
  fabric.gradle             Fabric's part of it (Loom, Fabric API, the store jar)
  forge.gradle              Forge's part of it (ModDevGradle Legacy, mixin refmap, the reobfuscated jar)
  neoforge.gradle           NeoForge's part of it (ModDevGradle)
  stonecutter.gradle        Which version the shared sources are written for right now (the "active" one)
website/                    orbitcosmetics.dev
```

### Adding a Minecraft version

The shared code compiles against every supported release, but the compiled classes differ (methods and classes
moved), so each version gets its own jar. The build uses [Stonecutter](https://stonecutter.kikugie.dev): every
version compiles the same sources in `Mod/src`, which are written for the newest version. Differences are handled
three ways:

* Names that changed (a class, a method, a package) are rewritten for older versions by the replacements in
  `Mod/build.gradle`, some only in the one file that uses them.
* Code that differs is written as `//? if >=26.1 {` … `//?} else {` … `//?}` comments; the inactive part stays
  commented out.
* A version's own `Mod/versions/<version>/src` holds whole classes that only exist per version (compat/Compat,
  compat/PreviewRenderer); a class there replaces a shared one of the same name.

Mod loaders are Stonecutter projects too: `1.20.1-forge` builds the same sources for Minecraft 1.20.1 on Forge,
`1.21.1-neoforge` for 1.21.1 on NeoForge (`//? if forge {` and `//? if neoforge {` mark their own code). Everything
Orbit asks of the loader is in `platform/OrbitPlatform`: the shared one is Fabric's, Forge's and NeoForge's are in
their projects' `src`. Forge's Minecraft uses Forge's own names in players' games, so the mixin annotation processor
writes a refmap and the jar is reobfuscated (`reobfJar`); NeoForge's uses Mojang's, so its jar is the plain one.

Minecraft before 26.1 is obfuscated: those versions build with Loom's remapping plugin and Mojang's names, and players
get the remapped jar (`remapJar`). Mixin targets there need full descriptors where a name alone would not be remapped.

To add a version: make its folder in `Mod/versions` with a `gradle.properties` (`minecraft_version`,
`minecraft_dependency`, `fabric_api_version`, `modmenu_version`, and `java_release` when it runs on an older Java),
copy compat/ from the closest version, add the version to `stonecutter { create(':Mod') { versions(...) } }` in
`settings.gradle`, and fix whatever no longer compiles or no longer finds its mixin target (start it once:
a mixin whose target is missing stops the game).

## Orbit Settings API

Orbit's settings screens are built on a library of their own, **Orbit Settings API** (`Mod/src/settings`, MIT): other
Fabric mods use it for settings screens in Orbit's look, in their own colours, and carry it inside their jar. Orbit's
Fabric jars carry it too (`orbit-settings-api-mc<version>-<library version>.jar`, nested); on Forge and NeoForge it is
part of Orbit's jar. Mod developers get it from the Gravity Studios catalogue's Maven repository
(`https://api.orbitcosmetics.dev/v1/catalog/maven`, `dev.orbit:orbit-settings-api`); how to use it:
[Mod/src/settings/README.md](Mod/src/settings/README.md). `./gradlew settingsApiRelease` releases a new version.

## How the EMF / Fresh Animations compatibility works

Entity Model Features applies its custom player animations to the vanilla `head`, `body`, arm and leg parts
at the end of `PlayerModel.setupAnim`, and its parts apply custom pivots in `translateAndRotate`. Orbit's
render layer walks the parts of the model that is actually being rendered, from the root to the body part,
and applies each part's own transform, so cosmetics follow custom animations, changed proportions and moved
pivots. Emotes are applied after the model (and EMF) posed the player. *Attach to: Vanilla model* in Settings
ignores replaced models entirely. EMF is optional.

## Known limitations

* Importing works by drag and drop or the folder; Minecraft has no native file picker.
* Cosmetics on slim (Alex) arms use the same anchor pivot, which sits half a pixel lower on slim arms.
* Sound and particle keyframes, animation controllers and quaternion interpolation are not supported.
* Cosmetics are not hidden by armor or held items.
* Other players' emotes reach you through Orbit Cloud, so they start up to about 2 seconds late.
* Emotes cannot move the whole player (only the six body parts). During an emote, model packs such as Fresh
  Animations are paused for that player.

## Credits

Emoji pictures: [Twemoji](https://github.com/jdecked/twemoji), licensed under
[CC-BY 4.0](https://creativecommons.org/licenses/by/4.0/) (made smaller, on one sheet). Emoji names:
[gemoji](https://github.com/github/gemoji), MIT. `tools/make_emoji.py` makes Orbit's emoji font from them.

## Website

The website in [`website/`](website/) is plain HTML and CSS (no build step, no API calls). Pushing changes to
`website/` on `main` publishes it to GitHub Pages at https://orbitcosmetics.dev through
[`.github/workflows/pages.yml`](.github/workflows/pages.yml). To preview it locally:
`python3 -m http.server --directory website 8080`, then open http://127.0.0.1:8080.
