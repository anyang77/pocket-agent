package dev.pocketagent.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import java.io.InputStream

internal fun <T> ContentResolver.readImportDocument(uri: Uri, read: (String, InputStream) -> T): T {
    val name = query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: uri.lastPathSegment.orEmpty()
    val displayName = name.substringAfterLast('/').substringAfterLast('\\')
    return (openInputStream(uri) ?: error("无法打开所选文件")).use { read(displayName, it) }
}
