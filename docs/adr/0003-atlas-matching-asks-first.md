# Atlas matching asks before it changes anything

When the player joins a world, the atlas picks a saved **Atlas** by the world's address and seed, so markers aren't lost when the same world turns up under a new address. Past an exact match it only suggests one ("This looks like ... Use that atlas?") and never **Uses** or **Merges** an atlas without the player saying so: a wrong guess would mix two worlds' markers on disk, which is much harder to untangle than asking once.

## Considered Options

- **Match automatically on seed alone**: turned down, because different servers can share a seed (a default or copied world), and some servers hide the seed altogether.
