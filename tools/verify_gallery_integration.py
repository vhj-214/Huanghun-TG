#!/usr/bin/env python3
"""Source-level regression checks for the staged official Gallery integration."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"

CORE = JAVA / "org/telegram/utils/gallery"
REQUIRED_CORE = {
    "GalleryAlbum.java", "GalleryChangeScheduler.java", "GalleryDiff.java",
    "GalleryItem.java", "GalleryMerge.java", "GallerySnapshot.java",
    "GallerySource.java", "GalleryStore.java", "GalleryUpdater.java",
    "MediaStoreGallerySource.java",
}
for name in REQUIRED_CORE:
    path = CORE / name
    assert path.is_file(), f"missing official Gallery core: {path}"
    assert "package org.telegram.utils.gallery;" in path.read_text(), name

for name in ("GalleryAlbums.java", "GalleryPhotoPool.java", "GalleryPhotoList.java"):
    path = JAVA / "org/telegram/messenger" / name
    assert path.is_file(), f"missing adapter: {path}"

media = (JAVA / "org/telegram/messenger/MediaController.java").read_text()
for marker in (
    "GalleryStore officialGalleryStore",
    "loadOfficialGalleryPhotosAlbums",
    "AlbumEntry(GalleryAlbum album, GalleryPhotoPool pool)",
    "updateFromGallery(org.telegram.utils.gallery.GalleryItem item)",
    "officialGalleryStore.onResume();",
):
    assert marker in media, f"missing integration marker: {marker}"

# The legacy picker contract remains intact: callers still enter through this method and
# receive albumsDidLoad via broadcastNewPhotos rather than a parallel notification API.
assert "public static void loadGalleryPhotosAlbums(final int guid)" in media
assert "NotificationCenter.albumsDidLoad" in media

strings = (ROOT / "TMessagesProj/src/main/res/values/strings.xml").read_text()
for name in ("AllMedia", "AllPhotos", "AllVideos", "InternalStorage", "SdCard"):
    assert f'name="{name}"' in strings, f"missing Gallery resource string: {name}"

print("Gallery integration source checks: PASS")
