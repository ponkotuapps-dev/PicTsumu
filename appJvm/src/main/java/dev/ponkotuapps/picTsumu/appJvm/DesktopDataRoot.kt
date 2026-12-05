package dev.ponkotuapps.picTsumu.appJvm

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/** 新しいアプリデータ領域を作成する。既存領域の権限は変更しない。 */
internal fun ensureDesktopDataRoot(root: Path) {
    if ("posix" in FileSystems.getDefault().supportedFileAttributeViews()) {
        Files.createDirectories(
            root,
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
        )
    } else {
        Files.createDirectories(root)
    }
}
