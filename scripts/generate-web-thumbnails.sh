#!/usr/bin/env bash
# Run from any directory with ImageMagick installed.
set -euo pipefail
cd "$(dirname "$0")/../webSite"
for base in . help; do
    mkdir -p "$base/thumbnails"
    for src in "$base"/images/*; do
        name=$(basename "$src")
        case "$name" in
            icon.png) size=96 ;;
            desktop-*|output-*) size=800 ;;
            *) size=960 ;;
        esac
        convert "$src" -thumbnail "${size}x${size}>" -strip -quality 85 \
            -define webp:alpha-quality=100 "$base/thumbnails/${name%.*}.webp"
    done
done
