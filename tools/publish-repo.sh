#!/usr/bin/env bash
set -euo pipefail

root_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
target=""
case $# in
    0) ;;
    2) [[ "$1" == "--push" && -n "$2" ]] && target="$2" ;;
esac
if [[ $# -ne 0 && -z "$target" ]]; then
    echo "Usage: $0 [--push <local-clone-or-git-url>]" >&2
    exit 2
fi

export ARC_SIGNING_KEY="${ARC_SIGNING_KEY:-$HOME/.config/arc-keys/release.pem}"
export ARC_PUBKEY="${ARC_PUBKEY:-$HOME/.config/arc-keys/release.pub}"
[[ -f "$ARC_SIGNING_KEY" && -f "$ARC_PUBKEY" ]] || {
    echo "Set ARC_SIGNING_KEY and ARC_PUBKEY to an existing Ed25519 release key pair." >&2
    exit 1
}

signer=$(openssl pkey -in "$ARC_SIGNING_KEY" -pubout -outform DER | base64 -w0)
pubkey=$(openssl pkey -pubin -in "$ARC_PUBKEY" -outform DER | base64 -w0)
pinned_key_file="$root_dir/arc-runtime/src/main/java/com/novacain/arc/runtime/pkg/OfficialSigningKey.kt"
pinned_key=$(sed -n 's/.*const val SPKI_BASE64 = "\([^"]*\)".*/\1/p' "$pinned_key_file")
[[ "$signer" == "$pubkey" && "$pubkey" == "$pinned_key" ]] || {
    echo "The signing key, public key and arc's official key pin must match." >&2
    exit 1
}

dist_dir="$root_dir/dist"
mkdir -p -- "$dist_dir"
work_dir=$(mktemp -d "$dist_dir/.publish.XXXXXXXX")
trap 'rm -rf -- "$work_dir"' EXIT
bash "$root_dir/tools/build-plugins.sh"
python3 "$root_dir/tools/build-repo.py" \
    --exclude hello-probe --exclude desk-mode --exclude screen-clips --exclude dev.novacain.arc.anitime \
    --pubkey "$ARC_PUBKEY" --output-dir "$work_dir/repo"
touch "$work_dir/repo/.nojekyll"
python3 "$root_dir/tools/render-catalog-readmes.py" "$work_dir/repo/repo.json"
rm -rf -- "$dist_dir/repo"
mv -- "$work_dir/repo" "$dist_dir/repo"
echo "Catalog ready at $dist_dir/repo"

[[ -n "$target" ]] || exit 0
push_remote=false
if [[ -d "$target" ]]; then
    clone_dir=$(cd -- "$target" && pwd -P)
else
    clone_dir="$work_dir/checkout"
    git clone -- "$target" "$clone_dir"
    push_remote=true
fi
[[ "$(git -C "$clone_dir" rev-parse --show-toplevel)" == "$clone_dir" && "$clone_dir" != "$root_dir" ]] || {
    echo "Pass the root of a separate arc-repo clone." >&2
    exit 1
}

# Preserve unrelated files and refuse to overwrite in-progress edits to generated paths.
paths=(.nojekyll README.md README.ru.md repo.json plugins)
[[ -z "$(git -C "$clone_dir" status --porcelain --untracked-files=all -- "${paths[@]}")" ]] || {
    echo "Commit or move local catalog changes before syncing." >&2
    exit 1
}
for path in "${paths[@]}"; do
    if [[ -L "$clone_dir/$path" ]]; then
        echo "Refusing to overwrite symbolic link $clone_dir/$path" >&2
        exit 1
    fi
done
rm -rf -- "$clone_dir/plugins"
for path in "${paths[@]}"; do
    cp -R -- "$dist_dir/repo/$path" "$clone_dir/"
done

if "$push_remote"; then
    git -C "$clone_dir" add -- "${paths[@]}"
    if ! git -C "$clone_dir" diff --cached --quiet; then
        git -C "$clone_dir" commit -m "Publish arc plugin catalog"
        git -C "$clone_dir" push origin HEAD
    fi
else
    echo "Synced generated files to $clone_dir"
fi
