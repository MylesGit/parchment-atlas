# Parchment Atlas

A hand-drawn map of the places a player has explored, kept in a book and filled in as they play. These are the
words the mod, its docs and its code use for what the player sees and keeps.

## The atlas

**Atlas**:
Everything kept for one world or server: the **Dimension Map** of each dimension and the **Markers**.
_Avoid_: world data, save, atlas folder

**Atlas Screen**:
The book the player opens to look at an **Atlas**.
_Avoid_: atlas (for the book itself), map screen

**Dimension Map**:
The part of an **Atlas** that covers one dimension: which chunks are **Explored** and how each one looks.
_Avoid_: dimension atlas

**Explored**:
Said of a chunk that is on a **Dimension Map**: one the player's game loaded, whether or not they walked there,
or one that came in with a **Share** or a **Merge**.
_Avoid_: visited, discovered, seen

## Markers

**Marker**:
A point on a **Dimension Map** with an icon and a **Name**, placed by the player or, for a **Death Marker**,
by the atlas.
_Avoid_: waypoint, pin

**Name**:
The text a player gives a **Marker**; it may be blank.
_Avoid_: label, title

**Note**:
An optional line of text on a **Marker**, shown under its **Name**.
_Avoid_: description, comment

**To-do**:
A **Marker** the player means to come back to, either Open or Done.
_Avoid_: task, quest

**Death Marker**:
A **Marker** the atlas places and manages itself where the player died. It never travels to another **Atlas**
or player.
_Avoid_: grave, skull marker

## Trails

**Play Session**:
One stay in a world, from joining it to leaving it.
_Avoid_: session (alone), visit

**Trip**:
The trail of where the player walked during one **Play Session**.
_Avoid_: route, path, track

## Between atlases and players

**Use**:
To make the world the player is in keep its **Atlas** in another, existing one from now on, for a world that
turned up under a new address.
_Avoid_: fold, link, switch

**Merge**:
To copy one **Atlas**'s **Explored** chunks and **Markers** into another; the one copied from stays as it was.
_Avoid_: fold, combine, import

**Share**:
To hand **Markers** or a **Dimension Map** to another player's **Atlas**, as a file or a chat link.
_Avoid_: export (for anything but an image)

**Export**:
To save a **Dimension Map** as a picture.
_Avoid_: save, share (for the image)
