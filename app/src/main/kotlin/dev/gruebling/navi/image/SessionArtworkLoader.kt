package dev.gruebling.navi.image

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.util.concurrent.ListenableFuture
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.gruebling.navi.core.data.di.ApplicationScope
import dev.gruebling.navi.core.playback.NaviUris
import dev.gruebling.navi.core.playback.di.ArtworkFallback
import dev.gruebling.navi.core.playback.di.SessionArtwork
import dev.gruebling.navi.core.ui.image.CoverArtRequest
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.guava.future

/**
 * Notification and lock screen artwork through the app's image loader: a cover the app has shown (or the session
 * loaded before) comes from Coil's memory or disk cache instead of the server, on every track change.
 */
@OptIn(UnstableApi::class)
internal class SessionArtworkLoader(
    private val context: Context,
    // Built on the first cover, off the main thread, not when the playback service starts.
    private val imageLoader: Lazy<ImageLoader>,
    private val fallback: BitmapLoader,
    private val scope: CoroutineScope,
) : BitmapLoader {
    override fun supportsMimeType(mimeType: String): Boolean = fallback.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = fallback.decodeBitmap(data)

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val (id, size) = NaviUris.coverOf(uri) ?: return fallback.loadBitmap(uri)
        return scope.future {
            val request = ImageRequest.Builder(context)
                .data(CoverArtRequest(id, size))
                // The session sends the bitmap to other processes (system UI, Bluetooth): no hardware bitmaps.
                .allowHardware(false)
                .build()
            when (val result = imageLoader.get().execute(request)) {
                is SuccessResult -> result.image.toBitmap()
                is ErrorResult -> throw IOException("Cover $id could not be loaded", result.throwable)
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object SessionArtworkModule {
    @OptIn(UnstableApi::class)
    @Provides
    @SessionArtwork
    fun sessionArtwork(
        @ApplicationContext context: Context,
        imageLoader: Lazy<ImageLoader>,
        @ArtworkFallback fallback: BitmapLoader,
        @ApplicationScope scope: CoroutineScope,
    ): BitmapLoader = SessionArtworkLoader(context, imageLoader, fallback, scope)
}
