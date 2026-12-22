# Atlas matching asks before it changes anything

When the player joins a world, the atlas picks a saved **Atlas** by the world's address and seed, so markers aren't lost when the same world turns up under a new address. Past an exact match it only suggests one ("This looks like ... Use that atlas?") and never **Uses** or **Merges** an atlas without the player saying so: a wrong guess would mix two worlds' markers on disk, which is much harder to untangle than asking once.

## Considered Options

- **Match automatically on seed alone**: turned down, because different servers can share a seed (a default or copied world), and some servers hide the seed altogether.
- **On 26.4, one map per server address**: servers stopped sending the seed in 26.4, so this would be simplest, but a server's lobby and survival worlds would be drawn over each other.
- **On 26.4, ask at every join**: always right, but it asks about worlds the atlas already knows.

## Without a seed (26.4)

The world's spawn point takes the seed's place: a known address and spawn point opens that atlas, and a new spawn point asks. On 26.2 and 26.3 the spawn point is saved next to the seed, so an atlas played there first is found after updating. What this can't do:

- Two worlds at one address with the same spawn point look the same and share an atlas.
- A world whose spawn point was moved is asked about once more, and so is a dimension with a spawn point of its own.
