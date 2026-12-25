


features we need:
crosshair indicator
idk just add more shit

## Appearance

Press **Right Shift → Settings** to change the **Interface style**, **Theme**, and **Accent color** independently.

- **Smooth** (default): antialiased rounded corners and the Inter font.
- **Minecraft**: the flat, square Crit layout (formerly Basic) with Minecraft's default font.

The panel defaults to **AMOLED** with **80% transparency**. Hover over a theme swatch to see its name. Click a swatch to select it or choose **Custom color...** to pick your own.

**Settings → Main menu → Crit custom menu** toggles the custom buttons, Crit logo, and skin preview together. Panorama and custom image backgrounds have separate switches; **Choose image...** opens the background picker.

Right-click the main menu doll to start or switch between running, the Floss, sitting and spinning. **Settings → Main menu** controls doll visibility, automatic playback and the delay between animations (1–15 seconds, default 5). The [Floss animation](src/main/resources/assets/critclient/animations/floss.json) adapts LittleT889’s recording and Calvin Kennedy’s motion capture under [CC BY-SA 4.0](src/main/resources/META-INF/licenses/Floss.txt).

The startup and resource-reload splash uses the standalone Crit logo, your colorway for the background, and your accent color and theme shape for the loading bar.

To move an overlay, open **Modules**, click the **Key Overlay**, **Overlays**, or **Armour HUD** card, then **Edit HUD layout...**. The switch on each card toggles that overlay.

The **Overlays** settings also include **Smooth text**, a background color picker, a transparency slider, and a corner-radius slider. These apply to the text readouts and compass. **0% transparency** gives a solid background; **100%** hides it. Set the corner radius to **0** for square corners. The layout editor previews the same styling.

Enable **Custom Nametag** to style player nametags with smooth text (on by default), a vertical offset, and the same background controls. Positive offsets move tags up. **Third Person Nametag** is a separate module with the same icon: enable it and switch to either third-person camera to see your own tag. It uses Custom Nametag styling when that module is enabled. Scroll the appearance settings if the window is too short to show every control.

Every module's settings page has a **Toggle key** button. Click it, then press a key to assign its toggle shortcut. **Backspace/Delete** clears the shortcut and **Escape** cancels. Shortcuts work in gameplay and are saved between sessions. Zoom has a separate **Hold key** setting. **Hit Effects** and **Kill Effects** each have an **Edit effects...** button and save their settings independently.

**Zoom** starts at the configured magnification when you hold its key (**Z** by default). While holding, scroll up to zoom in or down to zoom out, from **1× to 30×**. Scrolling adjusts the current hold without changing your hotbar slot; the next hold starts at your saved **Starting zoom**. Smooth zoom also eases wheel adjustments.

**Elytra Trail** leaves two thin, soft ribbons from the animated tips of your own elytra while gliding. The trails curve along your flight path, taper and fade, and finish fading after you land. Your trails are hidden in first person; use **F5** to see them in third person. Its settings include **Colour**, **Fade duration** (0.5–6 seconds), and **Width** (2–20 cm); it starts with white trails, a 3-second fade, and a 6.5 cm width. This is a local visual effect.

**Free Look** lets you orbit the camera in either third-person view without changing your character's aim or movement direction. Enable it in **Modules** and use **F5** to enter third person. Mouse sensitivity, inversion and cinematic smoothing follow Minecraft's settings, and the camera still stops at walls. Disable the module or switch to first person to return to normal aiming. Its **Toggle key** setting provides an optional shortcut.

**Death Cords** shows your death coordinates and dimension below the death-screen buttons, with an immediately available **Copy** button beside the coordinates. Copy puts `x y z` on the clipboard. **Show in chat** is on by default and adds a local message once per death, including with instant respawn; click that message to copy the coordinates. Turning off the chat option keeps the death-screen display and Copy button. Coordinates are captured at death and stay fixed when the screen resizes.

**Saturation** adjusts the completed game frame, including menus and the HUD. Its slider runs from **0%** (greyscale) through **100%** (original colours) to **300%** (extra vivid); enabling it starts at **135%**.

**Chat Tweaks** adds **Clear** and **Search** on the right above the chat input. Hover a message to reveal a small, background-free **Copy** action inside the right edge of its line; it copies the message text, including wrapped lines, without the username. Clear and Search use chat's translucent background and Minecraft font. **Rounded chat corners** in the module's settings rounds the message history panel, input and controls independently of the menu theme. Search matches text without case sensitivity and filters locally; closing Search or closing chat restores the full history. Enter in the search field returns focus to the chat input without sending a message. Clear removes the displayed chat history while preserving your previously typed commands.

Use **Up/Down** in the chat input to recall message history, then **Enter** to send immediately. History navigation keeps focus on the input; command suggestions and **Tab** completion still take priority.

The module gallery uses **128×128** transparent outline icons. See the [icon review sheet](docs/module-icons.png). [tools/module_icons.py](tools/module_icons.py) rasterizes the Lucide SVGs for Low Fire, Hit Effects and Custom Totem and leaves the other PNGs untouched.

## Combat visuals

Open **Right Shift → Modules** to enable these features:

- **Hitbox** uses Minecraft's native hitbox display for players. **Red when looking at a player** is enabled by default in its settings.
- **Low Fire** lowers the first-person flames to **30%** by default. Set **Fire height** to **0%** to hide the overlay or **100%** for its original position. World fire and damage stay unchanged.
- **Hit Effects** shows one burst when the server confirms your melee or projectile hit on a player or mob. It starts with **12 sparks** lasting up to **5 ticks (0.25 seconds)**. Choose fireworks or a particle and set a lifetime of **1–10 ticks**.
- **Kill Effects** creates a local effect at a player's death position. Choose fireworks and their colors, or a Minecraft particle. Mobs do not trigger it.
- **Custom Totem** starts with your current skin and **Mini Me**. Choose **Mini Me** (one pixel thick with textured edges), **Plushie** (big head and outstretched arms) or **3D Model** (full player proportions). All three use the regular totem's grip and scale in either hand. Enter another player's Minecraft username and press **Apply** or **Enter**. **Mine** restores your skin. The preview works with the module off. The item in your inventory, in hand, on the ground and during activation uses the selected style when enabled. If a skin is unavailable, the totem falls back to yours.
- **Combo Counter** appears on the third critical melee hit and counts each crit after that. Every hit resets the cooldown (3 seconds by default); regular hits keep the combo alive without increasing the count. The number shrinks as time runs out, then smoothly disappears. Colors progress through yellow, orange, red, green, and blue; counts of 8 and above stay purple.
- **TNT Timer** shows a countdown above each lit TNT within 64 blocks. Text is green above 2 seconds, yellow above 1 second, and red for the final second, switching to **KABOOM!** in the final quarter-second. It follows the TNT's fuse and hides with the HUD.
- **Damage Tint** changes the colour of the damage flash on entities, keeping Minecraft's flash timing and opacity.
- **Enchantment Glint** recolours the shimmer on enchanted items and armour. It keeps the current resource pack's pattern, texture filtering and Minecraft's glint movement. Both colour modules have a clickable colour swatch in their settings.

The escape menu displays a large Crit logo above its themed buttons, with a small Crit shortcut beside the other icon buttons. Your current skin appears beside the controls when there is enough room.

## Launcher skins

Crit Client loads shared offline skins from the instance's own config at startup, with no CustomSkinLoader. See [the launcher API and integration prompt](docs/crit-launcher-skins.md).

## Build and install on Windows

Builds name the mod after its Minecraft version: `build/libs/crit-client-26.2.jar` (with a separate `crit-client-26.2-sources.jar`). The mod's internal version remains independent of the filename.

Close Minecraft, then run `.\gradlew.bat installDefault --console=plain` to build and install into Crit Launcher's default instance in one command. The installer backs up the previous JAR to the instance's `game/critclient-backups` folder. Add `--offline` if Gradle's dependencies are already cached.
