package it.officina.desktopui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NoPhotography
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import it.officina.kernel.api.model.PhysicalObjectKey
import it.officina.kernel.api.ports.input.AssetStreamUseCases
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.readByteArray
import org.jetbrains.skia.Image as SkiaImage

/**
 * Hexagonal UI Image Loader: reads images exclusively through `AssetStreamUseCases` (`kotlinx-io` Source)
 * without ever touching `java.io.File` or SQLite directly from `desktop-ui`.
 */
class VaultImageCache(
    private val assetStreams: AssetStreamUseCases,
) {
    private val cache = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 48
    }

    suspend fun load(key: PhysicalObjectKey): ImageBitmap? {
        synchronized(cache) {
            cache[key.value]?.let { return it }
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = assetStreams.openAssetStream(key).use { source ->
                    source.readByteArray()
                }
                val bitmap = SkiaImage.makeFromEncoded(bytes).toComposeImageBitmap()
                synchronized(cache) {
                    cache[key.value] = bitmap
                }
                bitmap
            }.getOrNull()
        }
    }
}

val LocalVaultImageCache = staticCompositionLocalOf<VaultImageCache?> { null }

@Composable
fun VaultImage(
    objectKey: PhysicalObjectKey?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val cache = LocalVaultImageCache.current
    var bitmap by remember(objectKey) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(objectKey, cache) {
        bitmap = if (objectKey != null && cache != null) cache.load(objectKey) else null
    }

    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(OfficinaColors.SurfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.NoPhotography,
                contentDescription = contentDescription,
                tint = OfficinaColors.TextMuted.copy(alpha = 0.6f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
