package com.tangkinhcac.app.feature.profile

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import com.tangkinhcac.app.data.repository.ProfileImageUpload
import java.io.ByteArrayOutputStream

internal fun readProfileImage(
    resolver: ContentResolver,
    uri: Uri,
): ProfileImageUpload {
    val output = ByteArrayOutputStream()
    requireNotNull(resolver.openInputStream(uri)).use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= 5 * 1024 * 1024)
            output.write(buffer, 0, count)
        }
    }
    val bytes = output.toByteArray()
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth in 1..8000 && bounds.outHeight in 1..8000)
    require(bounds.outMimeType in setOf("image/jpeg", "image/png", "image/webp"))
    return ProfileImageUpload(bytes, bounds.outMimeType)
}
