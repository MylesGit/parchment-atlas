#!/usr/bin/env bash
# Uploads one jar to CurseForge. Usage: curseforge-upload.sh <jar> <minecraft versions> <mod version> <fabric|neoforge>
# The Minecraft versions are separated by commas; the file is named after the first.
# Needs CURSEFORGE_TOKEN (an API token from CurseForge's account settings). With DRY_RUN=true it checks the token,
# looks up the game versions and prints what it would upload, without uploading.
set -euo pipefail
jar=$1 games=$2 mc=${2%%,*} version=$3 loader=${4:-fabric}
case "$loader" in
  fabric) loader_name=Fabric ;;
  neoforge) loader_name=NeoForge ;;
  *) echo "::error::Unknown loader \"$loader\" (fabric or neoforge)."; exit 1 ;;
esac
project=1849560
api=https://minecraft.curseforge.com/api
if [ -z "${CURSEFORGE_TOKEN:-}" ]; then echo "::error::The CURSEFORGE_TOKEN secret isn't set."; exit 1; fi

# CurseForge identifies game versions, loaders and Java versions by number: look them up by name.
curl -sf -H "X-Api-Token: $CURSEFORGE_TOKEN" "$api/game/version-types" > types.json || { echo "::error::CurseForge refused the token (or is down)."; exit 1; }
curl -sf -H "X-Api-Token: $CURSEFORGE_TOKEN" "$api/game/versions" > versions.json
pick() { # <name> <type slug pattern>: the id of the game version with that name, in a type whose slug matches
  jq -r --arg name "$1" --arg type "$2" --slurpfile types types.json \
    '[($types[0][] | select(.slug | test($type)) | .id)] as $ids | [.[] | select(.name == $name and (.gameVersionTypeID as $t | $ids | index($t)))][0].id // empty' versions.json
}
ids=()
IFS=, read -ra wanted <<< "$games"
for want in "${wanted[@]/%/|^minecraft-}" "$loader_name|^modloader$" "Client|^environment$" "Java 25|^java$"; do
  id=$(pick "${want%%|*}" "${want#*|}")
  if [ -z "$id" ]; then echo "::error::CurseForge has no game version \"${want%%|*}\" (type ${want#*|})."; exit 1; fi
  echo "${want%%|*} -> $id"
  ids+=("$id")
done

case "$version" in *alpha*) type=alpha ;; *beta*|*rc*) type=beta ;; *) type=release ;; esac
awk -v h="## $version" '$0 == h {on = 1; next} on && /^## / {exit} on' CHANGELOG.md > notes.md
if [ ! -s notes.md ]; then echo "::error::CHANGELOG.md has no \"## $version\" section."; exit 1; fi
# Fabric API is needed on Fabric only, and Mod Menu exists only there.
if [ "$loader" = fabric ]; then
  relations='[{"slug": "fabric-api", "type": "requiredDependency"}, {"slug": "modmenu", "type": "optionalDependency"}]'
else
  relations='[]'
fi
jq -n --rawfile changelog notes.md --arg name "Parchment Atlas $version for $loader_name $mc" --arg type "$type" \
  --argjson ids "$(printf '%s\n' "${ids[@]}" | jq -s .)" --argjson relations "$relations" \
  '{changelog: $changelog, changelogType: "markdown", displayName: $name, gameVersions: $ids, releaseType: $type}
    + (if ($relations | length) > 0 then {relations: {projects: $relations}} else {} end)' > metadata.json
jq 'del(.changelog)' metadata.json
if [ "${DRY_RUN:-false}" = "true" ]; then echo "Dry run: not uploading $(basename "$jar")."; exit 0; fi

code=$(curl -s -o response.json -w '%{http_code}' -H "X-Api-Token: $CURSEFORGE_TOKEN" \
  -F "metadata=<metadata.json" -F "file=@$jar" "$api/projects/$project/upload-file")
if [ "$code" != 200 ]; then echo "::error::CurseForge upload failed (HTTP $code): $(cat response.json)"; exit 1; fi
echo "Uploaded $(basename "$jar") to CurseForge as file $(jq -r .id response.json)."
