# Drill Mod (Minecraft 26.3, Fabric)

## Get the .jar (no coding needed)
1. Create a free account on github.com and make a **new repository** (any name).
2. Click **"uploading an existing file"** and drag in EVERYTHING from this folder
   (including the hidden `.github` folder). Commit.
3. Open the **Actions** tab. A build named "build" starts by itself (takes ~3-5 min).
4. When it is green, open it and download **Artifacts** at the bottom. Inside is `drillmod-1.0.0.jar`.
5. Put that jar AND Fabric API (for 26.3) into your `mods` folder.

If the build is red: open it, copy the red error text, and send it to Claude to get a fix.

## In game
- Drill: iron / diamond pickaxe / chest / furnace. Place it, give it fuel, it digs 3x3 forward.
- Smart Drill: Drill surrounded by 8 diamond blocks.
- Smart Wand: ender pearl above 2 sticks. Right-click Smart Drill, then a single chest.
  Shift + right-click the linked chest to unlink.
