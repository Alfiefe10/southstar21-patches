package app.southstar21.patches.youtubemusic.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    val COMPATIBILITY_YOUTUBE_MUSIC = Compatibility(
        name = "YouTube Music",
        packageName = "com.google.android.apps.youtube.music",
        // APKMirror has this version as one plain APK per architecture.
        apkFileType = ApkFileType.APK,
        appIconColor = 0xFF0033,
        targets = listOf(
            // Only this version is offered. Many hooks find obfuscated code by its shape (the
            // layout style, the Litho children and element encoding, the audio sink's volume, the
            // seek bar's heights, the player state), so on any other version a patch can fail to
            // apply or hook a method that only looks the same (on 9.46.51, Player tweaks loses its
            // seek bar, times and button sizes). Unlike Instagram, there's no "any version" target.
            AppTarget(
                version = "9.51.51",
            ),
        ),
    )
}
