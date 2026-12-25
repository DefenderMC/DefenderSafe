# DefenderSafe 🔒

**Safes with a PIN for survival Minecraft, and a drill that breaks them open. No mods for players.**

![A safe, a safe with a drill, and an open safe](docs/safe.png)

<sub>Pictures are drawn from the plugin's own models, not taken in the game.</sub>

**New here?** [Install it](#install), then follow [the guide](#the-guide). It explains every item and every button.

## What it can do

- **A safe with 27 slots**, opened with a 4-digit PIN on a real keypad
- **3 wrong tries**, then that player has to wait 5 minutes
- **A drill** that opens a safe in 3 minutes. The owner gets a warning with the place
- **Fair raids**: the drill only works while the owner is online, and 5 hits by the owner stop it

## Install

1. Download the jar from [Releases](https://github.com/DefenderMC/DefenderSafe/releases) and put it into the `plugins` folder of your Paper server.
2. Set [DefenderPack](https://github.com/DefenderMC/DefenderPack) as the server's resource pack. [Here is how](https://github.com/DefenderMC/DefenderPack#how-to-install-it). Without it the items and screens look broken.
3. Restart.

Optional: **PacketEvents**. It hides the player's own items while a screen is open.

## The guide

1. [Make a safe](#1-make-a-safe)
2. [Open it](#2-open-it)
3. [Break into a safe](#3-break-into-a-safe)
4. [Stop a drill](#4-stop-a-drill)
5. [Fix a broken safe](#5-fix-a-broken-safe)
6. [Move your safe](#6-move-your-safe)

### 1. Make a safe

<img src="docs/recipes/safe.png" width="400" alt="Safe: block of iron, obsidian, block of iron, obsidian, comparator, obsidian, block of iron, obsidian, block of iron">

1. Place it. The keypad opens by itself.
2. Type **4 numbers** and press the green button **SAVE**. That is your PIN, so don't forget it.

### 2. Open it

![The keypad, and the keypad after 3 wrong tries](docs/screen.png)

1. Right-click the safe.
2. Type the PIN and press **OPEN**. CLEAR starts again.

There are 27 slots inside. Tell a friend the PIN, and they can open it too. After 3 wrong tries a player has to wait 5 minutes.

### 3. Break into a safe

<img src="docs/recipes/drill.png" width="400" alt="Safe Drill: block of iron, block of redstone, block of iron, diamond, blaze rod, diamond, diamond, netherite ingot, diamond">

1. Wait until **the owner is online**. The drill does not start without them.
2. Right-click the safe with the **Safe Drill**.
3. Guard it for **3 minutes**. The bar shows how far it is.
4. Then the safe is open, and everybody can take things out.

The drill works once. After that it is gone.

### 4. Stop a drill

When somebody drills your safe, you get a warning with the place. Run there and **hit the drill 5 times**. It drops, and you can keep it. Only the owner can stop it.

### 5. Fix a broken safe

Hold **2 blocks of iron** and right-click your safe. The PIN stays the same.

### 6. Move your safe

Take everything out first. Then right-click it and press **PICK UP** on the keypad. **NEW PIN** is for changing the PIN. Only the owner has these two buttons.

## Commands

| Command | What it does | Permission |
|---|---|---|
| `/safe [player]` | Gives a safe | `defender.safe` |
| `/safe drill [player]` | Gives a drill | `defender.safe` |
| `/safe remove` | Removes the safe you look at and drops what is inside | `defender.safe` |
| `/recipes` | The recipes of all Defender plugins | everyone |

OPs have the permission.

## Build it yourself

You need Java 21 or newer and Maven.

```
mvn package
```

The jar is then `target/DefenderSafe-1.1.0.jar`.

## Good to know

- PINs are not saved as numbers, only a hash of them. A 4-digit PIN is still short, so don't use one that you use anywhere else.
- The inner names `stalin:` and `stalinradio` are from the first version. Items that players already own depend on them, so they stay.
- If the server used the plugin under its old name, StalinSafe, its folder is copied over at the first start.

## About

Made by Defender_XD1 for our own SMP, with a lot of help from AI. Tested on Paper 26.3.

## Licence

[GPL-3.0](LICENSE). It uses the API of PacketEvents (GPL-3.0).
