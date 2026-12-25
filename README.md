<p align="center">
  <img src="src/main/resources/assets/hontun/icon.png" width="120" alt="Hontun">
</p>

# METEOR ADDON - HONTUN

A Meteor Client addon for Minecraft 26.2 and 26.3 - fully recolorable interface that restyles Meteor's ClickGUI and Minecraft's own menus.

🌐 **Website:** [hontun.xyz](https://hontun.xyz) · [Try the ClickGUI in your browser](https://hontun.xyz/demo/)

🗨️ **Discord:** [discord.gg/KvfJnpnBjT](https://discord.gg/invite/KvfJnpnBjT)

Built heavily with AI.

Requires [Meteor Client](https://github.com/MeteorDevelopment/meteor-client) and Fabric API.
[ViaFabricPlus](https://github.com/ViaVersion/ViaFabricPlus) is optional and adds the version picker.

## 🧩 MODULES

- `Anticheat Detect` Tells you which anticheat the server runs when you join, then turns itself off.
- `Anti Exploit` Stops packets made to crash or freeze your client, such as broken items, huge text,
  packet floods and fake screens.
- `BESP` ESP that keeps showing players and entities when a server tries to hide them.
- `BFreeCam` Freecam with its own speed that also turns your real player to where the camera looks.
- `BXray` Shows ores through walls, even after an anti-xray hides them again.
- `Captcha Solver` Reads map captchas (Sonar, LimboFilter, nAntiBot, AquaAntiBot, ProstoCaptcha and
  similar) and types the code for you, or only suggests it.
- `Channel Fetcher` Records the plugin channels a server uses and what it sends on them.
- `Channel Sender` Sends your own data on any plugin channel and shows what the server sent back.
  `.channelsender preset save/load/list/delete` keeps your payloads, and a few come with it.
- `DeathFreecam` Adds a `Freecam` button to the death screen and marks where you died. `R` takes you
  back to the death screen.
- `Free Interact` Lets you attack while using an item and use items while paddling a boat.
- `Gamemode Notify` Tells you when someone changes their gamemode.
- `Item Data` Shows which plugin an item is from and its id. Hold `Alt` to see all of its data.

## ⌨️ COMMANDS

- `.cmdprobe` `enum` Lists commands and plugins that a plugin hider tries to hide.<br>
  &emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`list` Lists the commands the server sent you.<br>
  &emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`args <command>` Shows what the server suggests after that command.<br>
  &emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`raw <buffer>` Sends your own tab-completion request and prints the answer.
- `.copy` `tab`, `scoreboard` or `holograms on/off` Copies the server's tab list, sidebar or the
  holograms you click into configs for TAB, DecentHolograms, FancyHolograms, PhoenixHolograms and
  CMI, animations included. `bossbar` copies the boss bars for TAB, `npc on/off` the NPCs you click
  for FancyNpcs, Citizens and PhoenixNPCs, and `motd` the MOTD for server.properties, MiniMOTD and
  Velocity. `menu on/off` shows a `Copy menu` button on server menus, which saves them for
  DeluxeMenus and zMenu, and `menu record` saves every page you go through. `sound` lists the sounds
  that just played. With `item on` you copy items with `Z` and see what a player, mob or NPC wears
  with `K`, `item menu` opens the items you copied and `item load` gives you the last one in creative.
  `pack` saves the server's resource pack for Nexo and ItemsAdder, with its items, glyphs and blocks.
  Everything is saved in `hontun/copy/<server>/`.
- `.inspect` `scoreboard` Shows how the sidebar is built and which plugin most likely made it.<br>
  &emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`tab` Shows what the tab list is made of, with real, fake and hidden players.<br>
  &emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`bossbar` Shows how the boss bars are built and which plugin made them.
- `.center` `position` Snaps you to the middle of your block. Plain `.center` does the same.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`look` Snaps your view to the nearest of the 8 directions and levels your pitch.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`both` Does `position` and `look` at once.
- `.foreach` Runs a command for every player (`players`) or a number of times, with optional delays.
  Use `%player%` for each player's name or `%iteration%` for the loop number.
- `.reconnect` Rejoins the current server (alias `.rejoin`). Add a name to rejoin as that offline
  account.
- `.toggletab` Keeps the player list open so you do not have to hold the key.
- `.botsettings` Opens the bot menu. Everything below is in the menu too.<br>
  &emsp;&emsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`join [count]` Sends that many bots to the server you are on.<br>
  &emsp;&emsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`copymove <player> [space]` The bots follow that player, `space` blocks behind. `me` is you and `off` stops them.<br>
  &emsp;&emsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`copyactions on/off` The bots hit and mine what that player does.<br>
  &emsp;&emsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`hostile on/off` The bots go after whoever you hit and whatever hurts you.<br>
  &emsp;&emsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`target [player]` The bots go after that player. Without a name they stop.<br>
  &emsp;&emsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`afk <id> [off]` Leaves that bot standing where it is. `near` or `click` picks one without its ID.<br>
  &emsp;&emsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`leave <id>` Disconnects that bot. `all`, `near` and `click` work too.<br>
  &emsp;&emsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`copychat on/off` The bots repeat your chat messages.<br>
  &emsp;&emsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`copycommands on/off` The bots run your commands, except logins.<br>
  &emsp;&emsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;`send <id> <message>` Sends a message or a command as that bot, `send all <message>` as every bot.
- `.slotid` `on`, `off` or `toggle` Shows slot IDs in container tooltips. On by default.
- `.server` `info` Opens the server info window. Plain `.server` does the same.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`anticheat` The anticheat the server runs and what gave it away.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`channels` The plugin channels of the server and its proxy, with the data they sent.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`traffic` What the server sends you and how much of it.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`activity` What the server did to your client: cookies, packs, dialogs, server switches and blocked packets.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`plugins` Scans the server's plugins and sorts them into anticheat, anti-xray, anti-exploit, plugin hider and other.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`plugins default` Only what `/version` suggests.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`plugins namespace` Only the commands the server sent you.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`plugins channels` Only the plugin channels.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`plugins bypass` Only the tricks that get past plugin hiders.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`plugins query` Only the server's Query, which also knows plugin versions.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`players` Finds everyone online, including players hidden from the tab list.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`seed` Shows whether the server protects its seed. `Compute` works it out from the bedrock you have seen, which can take a long time. `on`, `off` or `toggle` turns the collecting on or off.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`version` Works out the real server version, even behind ViaVersion.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;`software` Guesses the server software and the proxy in front of it.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;Paper, Purpur, Folia, Leaf, Canvas, FlameMC, DivineMC, Pufferfish, Pluto, Plazma, UniverseSpigot, Leaves, ShreddedPaper, GolemPaper,<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;AdvancedSlimePaper, Gale, SparklyPaper, Luminol, Lophine, Kaiiju, Sakura, Horizon, MultiPaper, Mint, Foldenor, Yatopia, Tuinity,<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;Airplane, Akarin, PandaSpigot, WindSpigot, NachoSpigot, TacoSpigot, SportPaper, FlamePaper, KigPaper, BurritoSpigot,<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;DashSpigot, IonSpigot, SternalSpigot, PulseSpigot, ArcadePaper, CloudSpigot,<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;CraftBukkit, Spigot, Vanilla, Fabric, Quilt, Forge, NeoForge, Cleanroom, Sponge, Youer, Arclight, Mohist, Magma, Ketting, Banner,<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;CatServer, Cardboard, Silkard, Crucible, Thermos,<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;Minestom, Pumpkin, SteelMC, FerrumC, QuasarMC, Glowstone, Cuberite, MCHPRS, bareiron, Obsidian, flying-squid, Hyperion,<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;PicoLimbo, NanoLimbo, LOOHP Limbo.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;Proxies: Velocity, Velocity-CTD, VeloFlame, BungeeCord, Waterfall, NullCordX, Travertine, HexaCord, BotFilter, Gate, ViaProxy, PaperProxy, ZenithProxy, mc-router.<br>
  &emsp;&emsp;&emsp;&ensp;&thinsp;&thinsp;&thinsp;&hairsp;&emsp;&emsp;&emsp;&emsp;&ensp;&thinsp;Proxy limbos: LimboAPI, Sonar, VeloFlame and NullCordX verification worlds.

## 🎨 THEMES

✨ One color picker drives everything. Set `palette-color` and every accent, gradient and highlight
follows it live.

Hontun has its own tab in the ClickGUI, right after `GUI`. Pick one of six looks in
`ClickGUI -> Hontun -> ui-mode`:

| Mode | Look |
|---|---|
| `Vanilla` | Minecraft's own look. The ClickGUI is made of Minecraft's buttons and panels. |
| `HVanilla` | Minecraft's square shapes as translucent panels with a thin accent outline. |
| `Modern1` | Flat panels, soft gradients, rounded corners. |
| `Modern2` | Default. Chamfered corners, thin accent outlines with a soft glow and pixel icons. |
| `SmogClient` | Rounded black and white look from SmogClientPro with animated particles. Ignores `palette-color`. |
| `Terminal` | Square black console look with a monospace font. |

Every mode has its own ClickGUI, and `click-gui` lets you mix them.

The `Terminal` ClickGUI works like a console. Move with `j`/`k`, change a line with `Space` or
`Enter`, step numbers and choices with `h`/`l`, fold a section with `z` and search with `Ctrl+F`.
`:w copy` and `:r paste` copy and paste a module's settings. Its `Terminal` and `Rain` groups in the
Hontun tab change the prompt, line numbers, scanlines and the digital rain.

The ClickGUI also has a light mode, `light-mode` in the same tab. `Terminal` has none.

## 🖥️ INTERFACE

- `Title screen` The Hontun badge replaces the Minecraft logo. After an update, click the dot next to
  Hontun's credit line to see what is new.
- `Multiplayer` Shows your account, your skin and whether a proxy is active. Every server has its
  country flag, player count and ping.
- `Server list search` Start typing to filter the list by name or MOTD. `plugin:luckperms`,
  `ac:grim`, `country:cz`, `version:26.2`, `software:folia` and `ip:play.` filter by what Hontun knows
  about the servers, and a minus in front turns one around. `Ctrl+Z` brings back a deleted server.
- `Server list info` Select a server to see its address, DDoS protection, country, ping history and
  your visits. If its Query is on, you also see its software, plugins and players without joining.
  Every visit is saved in `hontun/server-log/` and you can go back to it in the Servers tab.
- `Bot scan` `Scan with bot` sends a bot to the selected server while you stay in the menu. It
  registers by itself, gets past captchas and runs the same checks as `.server`.
- `Server info window` `.server` shows everything Hontun found about the server you are on: Overview,
  Software, Anticheat, Version, Plugins, Players, World, Seed, Connection, Traffic, Channels, Cookies
  and Activity. `Ctrl+F` searches all pages and a right click on a plugin, player or address opens a
  menu.
- `Resource packs` Every pack you load is inspected. You see which plugin built it (ItemsAdder, Nexo,
  Oraxen, CraftEngine, ModelEngine and more) and whether it hides an exploit, and `Browse` opens its
  items, mobs, glyphs, fonts, sounds and models.
- `Resource pack prompt` Shows how big the pack is and where it comes from. `Check` looks inside
  before you accept it.
- `Disconnect screen` One button does what helps: switches the version or account, accepts the pack
  and rejoins, or waits until the server is back.
- `In-game notices` A card after joining sums up the server and what changed since last time. Hontun
  also warns you before armor, a tool or an effect runs out and before a restart.
- `HUD elements` The notices are elements of Meteor's HUD, so its editor moves them or turns them off.
  You can also add `Hontun Info Bar` and `Hontun Bots`. `hontun.server`, `hontun.software`,
  `hontun.version`, `hontun.anticheat`, `hontun.plugins`, `hontun.proxy`, `hontun.time` and
  `hontun.seed` work in Meteor's text elements.
- `Message card` Right click a chat message to see its commands, links, sender and plugin, or to copy
  it as text, MiniMessage or JSON.
- `Bot menu` `.botsettings` opens it. Send bots to the server you are on, let them follow you, copy
  you and fight in 1.8 or 1.9 style, write as any of them and watch what they do in a console.
- `Country flags` Show where each server is hosted. Turn them off with `server-country-flags` if you
  do not want to send server addresses to a third-party lookup.
- `Connect screen` Shows every step of joining with its time, so you see where it got stuck.
- `Accounts` Account manager with a 3D model of your skin, search and offline, Microsoft, The Altening
  and session token login.
- `Proxies` Proxy manager that can check all your proxies at once.
- `Versions` Protocol version picker. You can also set a version for a single server in `Edit`.
- `Containers` Inventories, chests and other containers in your theme, with a configurable background
  (`container-background`).
- `Sliders` FOV, volume and every other slider in your theme.
- `Menu background` An animated background instead of the panorama. Pick `BlockyParticles`,
  `RoundedParticles`, `BlockyHorizon` or `Matrix` in `menu-scene`.
- `Cursors` The mouse cursor and the crosshair match your theme. Turn them off with `custom-cursor`
  and `custom-crosshair`.
- `Screen transitions` Screens fade into each other. Pick `FadeZoom`, `Fade` or `Off` in
  `screen-transition`.
- `Lag Notifier` Meteor's lag notifier in your theme, down to the millisecond.
- `Chat` `[Hontun]` prefix in the accent color.

Click a theme below to see its screenshots.

<details open>
<summary><b>Modern2</b> - chamfered corners, accent glow, corner brackets (default)</summary>
<table>
<tr>
<td width="50%"><b>Title screen</b><br><img width="100%" src="docs/screenshots/HModern2_main.png" alt="Modern2 title screen"></td>
<td width="50%"><b>Server list</b><br><img width="100%" src="docs/screenshots/HModern2_multiplayer.png" alt="Modern2 server list"></td>
</tr>
<tr>
<td><b>Reorder by dragging</b><br><img width="100%" src="docs/screenshots/HModern2_multiplayer_drag.png" alt="Modern2 drag to reorder"></td>
<td><b>Accounts</b><br><img width="100%" src="docs/screenshots/HModern2_accounts.png" alt="Modern2 accounts"></td>
</tr>
<tr>
<td><b>Versions</b><br><img width="100%" src="docs/screenshots/HModern2_versions.png" alt="Modern2 versions"></td>
<td><b>Proxies</b><br><img width="100%" src="docs/screenshots/HModern2_proxies.png" alt="Modern2 proxies"></td>
</tr>
<tr>
<td><b>ClickGUI</b><br><img width="100%" src="docs/screenshots/HModern2_clickgui.png" alt="Modern2 ClickGUI"></td>
<td><b>Module settings</b><br><img width="100%" src="docs/screenshots/HModern2_clickgui_module.png" alt="Modern2 module settings"></td>
</tr>
<tr>
<td width="50%"><b>Server list info</b><br><img width="100%" src="docs/screenshots/HModern2_server_panel.png" alt="Modern2 server list info"></td>
<td width="50%"><b>Server info window</b><br><img width="100%" src="docs/screenshots/HModern2_server_menu.png" alt="Modern2 server info window"></td>
</tr>
</table>
</details>

<details>
<summary><b>Modern1</b> - flat panels, soft gradients, rounded corners</summary>
<table>
<tr>
<td width="50%"><b>Title screen</b><br><img width="100%" src="docs/screenshots/HModern1_main.png" alt="Modern1 title screen"></td>
<td width="50%"><b>Server list</b><br><img width="100%" src="docs/screenshots/HModern1_multiplayer.png" alt="Modern1 server list"></td>
</tr>
<tr>
<td><b>Reorder by dragging</b><br><img width="100%" src="docs/screenshots/HModern1_multiplayer_drag.png" alt="Modern1 drag to reorder"></td>
<td><b>Accounts</b><br><img width="100%" src="docs/screenshots/HModern1_accounts.png" alt="Modern1 accounts"></td>
</tr>
<tr>
<td><b>Versions</b><br><img width="100%" src="docs/screenshots/HModern1_versions.png" alt="Modern1 versions"></td>
<td><b>Proxies</b><br><img width="100%" src="docs/screenshots/HModern1_proxies.png" alt="Modern1 proxies"></td>
</tr>
<tr>
<td><b>ClickGUI</b><br><img width="100%" src="docs/screenshots/HModern1_clickgui.png" alt="Modern1 ClickGUI"></td>
<td><b>Module settings</b><br><img width="100%" src="docs/screenshots/HModern1_clickgui_module.png" alt="Modern1 module settings"></td>
</tr>
<tr>
<td width="50%"><b>Server list info</b><br><img width="100%" src="docs/screenshots/HModern1_server_panel.png" alt="Modern1 server list info"></td>
<td width="50%"><b>Server info window</b><br><img width="100%" src="docs/screenshots/HModern1_server_menu.png" alt="Modern1 server info window"></td>
</tr>
</table>
</details>

<details>
<summary><b>SmogClient</b> - rounded black and white look with the SF font</summary>
<table>
<tr>
<td width="50%"><b>Title screen</b><br><img width="100%" src="docs/screenshots/SmogClient_main.png" alt="SmogClient title screen"></td>
<td width="50%"><b>Server list</b><br><img width="100%" src="docs/screenshots/SmogClient_multiplayer.png" alt="SmogClient server list"></td>
</tr>
<tr>
<td><b>Reorder by dragging</b><br><img width="100%" src="docs/screenshots/SmogClient_multiplayer_drag.png" alt="SmogClient drag to reorder"></td>
<td><b>Accounts</b><br><img width="100%" src="docs/screenshots/SmogClient_accounts.png" alt="SmogClient accounts"></td>
</tr>
<tr>
<td><b>Versions</b><br><img width="100%" src="docs/screenshots/SmogClient_versions.png" alt="SmogClient versions"></td>
<td><b>Proxies</b><br><img width="100%" src="docs/screenshots/SmogClient_proxies.png" alt="SmogClient proxies"></td>
</tr>
<tr>
<td><b>ClickGUI</b><br><img width="100%" src="docs/screenshots/SmogClient_clickgui.png" alt="SmogClient ClickGUI"></td>
<td><b>Module settings</b><br><img width="100%" src="docs/screenshots/SmogClient_clickgui_module.png" alt="SmogClient module settings"></td>
</tr>
<tr>
<td width="50%"><b>Server list info</b><br><img width="100%" src="docs/screenshots/SmogClient_server_panel.png" alt="SmogClient server list info"></td>
<td width="50%"><b>Server info window</b><br><img width="100%" src="docs/screenshots/SmogClient_server_menu.png" alt="SmogClient server info window"></td>
</tr>
</table>
</details>

<details>
<summary><b>Terminal</b> - square black console look with a monospace font</summary>
<table>
<tr>
<td width="50%"><b>Title screen</b><br><img width="100%" src="docs/screenshots/Terminal_main.png" alt="Terminal title screen"></td>
<td width="50%"><b>Server list</b><br><img width="100%" src="docs/screenshots/Terminal_multiplayer.png" alt="Terminal server list"></td>
</tr>
<tr>
<td><b>Accounts</b><br><img width="100%" src="docs/screenshots/Terminal_accounts.png" alt="Terminal accounts"></td>
<td><b>Versions</b><br><img width="100%" src="docs/screenshots/Terminal_versions.png" alt="Terminal versions"></td>
</tr>
<tr>
<td><b>Proxies</b><br><img width="100%" src="docs/screenshots/Terminal_proxies.png" alt="Terminal proxies"></td>
<td><b>ClickGUI</b><br><img width="100%" src="docs/screenshots/Terminal_clickgui.png" alt="Terminal ClickGUI"></td>
</tr>
<tr>
<td><b>Module settings</b><br><img width="100%" src="docs/screenshots/Terminal_clickgui_module.png" alt="Terminal module settings as esp.conf"></td>
<td><b>Find</b><br><img width="100%" src="docs/screenshots/Terminal_find.png" alt="Terminal find window"></td>
</tr>
<tr>
<td width="50%"><b>Server list info</b><br><img width="100%" src="docs/screenshots/Terminal_server_panel.png" alt="Terminal server list info"></td>
<td width="50%"><b>Server info window</b><br><img width="100%" src="docs/screenshots/Terminal_server_menu.png" alt="Terminal server info window"></td>
</tr>
</table>
</details>

<details>
<summary><b>HVanilla</b> - Minecraft's square shapes as translucent panels with a thin accent outline</summary>
<table>
<tr>
<td width="50%"><b>Title screen</b><br><img width="100%" src="docs/screenshots/HVanilla_main.png" alt="HVanilla title screen"></td>
<td width="50%"><b>Server list</b><br><img width="100%" src="docs/screenshots/HVanilla_multiplayer.png" alt="HVanilla server list"></td>
</tr>
<tr>
<td><b>Reorder by dragging</b><br><img width="100%" src="docs/screenshots/HVanilla_multiplayer_drag.png" alt="HVanilla drag to reorder"></td>
<td><b>Accounts</b><br><img width="100%" src="docs/screenshots/HVanilla_accounts.png" alt="HVanilla accounts"></td>
</tr>
<tr>
<td><b>Versions</b><br><img width="100%" src="docs/screenshots/HVanilla_versions.png" alt="HVanilla versions"></td>
<td><b>Proxies</b><br><img width="100%" src="docs/screenshots/HVanilla_proxies.png" alt="HVanilla proxies"></td>
</tr>
<tr>
<td><b>ClickGUI</b><br><img width="100%" src="docs/screenshots/HVanilla_clickgui.png" alt="HVanilla ClickGUI"></td>
<td><b>Module settings</b><br><img width="100%" src="docs/screenshots/HVanilla_clickgui_module.png" alt="HVanilla module settings"></td>
</tr>
<tr>
<td width="50%"><b>Server list info</b><br><img width="100%" src="docs/screenshots/HVanilla_server_panel.png" alt="HVanilla server list info"></td>
<td width="50%"><b>Server info window</b><br><img width="100%" src="docs/screenshots/HVanilla_server_menu.png" alt="HVanilla server info window"></td>
</tr>
</table>
</details>

<details>
<summary><b>Vanilla</b> - vanilla-looking Minecraft menus, ClickGUI made from Minecraft's own textures</summary>
<table>
<tr>
<td width="50%"><b>ClickGUI</b><br><img width="100%" src="docs/screenshots/Vanilla_clickgui.png" alt="Vanilla ClickGUI"></td>
<td width="50%"><b>Module settings</b><br><img width="100%" src="docs/screenshots/Vanilla_clickgui_module.png" alt="Vanilla module settings"></td>
</tr>
<tr>
<td><b>Server list info</b><br><img width="100%" src="docs/screenshots/Vanilla_server_panel.png" alt="Vanilla server list info"></td>
<td><b>Server info window</b><br><img width="100%" src="docs/screenshots/Vanilla_server_menu.png" alt="Vanilla server info window"></td>
</tr>
</table>
</details>

<details>
<summary><b>ClickGUI</b> - dark and light mode</summary>
<table>
<tr>
<td width="50%"><b>Dark</b><br><img width="100%" src="docs/screenshots/ClickGUI_dark.png" alt="ClickGUI dark"></td>
<td width="50%"><b>Light</b><br><img width="100%" src="docs/screenshots/ClickGUI_light.png" alt="ClickGUI light"></td>
</tr>
</table>
</details>

## 🔨 BUILDING

Needs JDK 25.

```
./gradlew build
./gradlew build -Pminecraft_version=26.3
```

The first line builds the Minecraft 26.2 jar, the second the 26.3 jar. Both land in `build/libs/`
as `hontun-<version>-26.2.jar` and `hontun-<version>-26.3.jar`. On Windows use `.\gradlew` and
quote the argument in PowerShell: `.\gradlew build "-Pminecraft_version=26.3"`.

## 🙏 CREDITS

- [Meteor Client](https://github.com/MeteorDevelopment/meteor-client)
- [ViaFabricPlus](https://github.com/ViaVersion/ViaFabricPlus)
- [Catppuccin Addon](https://github.com/X-C-0/catppuccin-addon) by Pindour - ClickGUI
- [DupersUnited](https://github.com/YAYLOLDEV/du-addon-public) by YAYLOLDEV - part of Real Version
- [Meteor Rejects](https://github.com/AntiCope/meteor-rejects) by Cloudburst - `Gamemode Notify`
- [AntiP2W-Addon](https://github.com/AntiP2WDevelopment/AntiP2W-Addon) by 0x06 - `Free Interact`, `Anti Exploit`
- [ParadiseClient-X](https://github.com/ParadiseDevelopments/ParadiseClient-X) by SpigotRCE - `.toggletab`
- [LiquidBounce](https://github.com/CCBlueX/LiquidBounce) by CCBlueX - `Anticheat Detect`
- [FDPClient](https://github.com/SkidderMC/FDPClient) by SkidderMC - `Anticheat Detect`
- [Draggable Lists](https://github.com/mrmelon54/draggable_lists) by MrMelon54 - drag to reorder servers and packs
- [SlotID Tooltip](https://modrinth.com/mod/slotid-tooltip) by Aurick - `.slotid`
- [Autism-Client](https://github.com/AutismDevelopment/Autism-Client) by AutismDevelopment - plugin detection from namespaces and channels
