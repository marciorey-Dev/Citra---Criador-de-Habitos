package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.content.ContextCompat
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.intercept.Interceptor
import coil.memory.MemoryCache
import coil.request.ErrorResult
import coil.request.ImageResult
import coil.size.Dimension
import coil.size.Precision
import com.example.ui.screens.organization.notes.DocumentCardPreviewCache
import com.example.util.DevicePerformanceHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import okio.Timeout
import java.io.IOException

/**
 * Application entry point configuring Citra's offline-safe Coil ImageLoader with
 * hardware-adaptive RAM/disk caches, Lite Mode 720p RGB_565 decoding, and memory-trim handling.
 */
class CitraApplication : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        DevicePerformanceHelper.isLiteModeActive(this)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                com.example.notifications.NotificationHelper.initNotificationChannels(this@CitraApplication)
                com.example.notifications.AlarmWatchdogWorker.schedulePeriodicWatchdog(this@CitraApplication)
                com.example.data.backup.EmptyTrashWorker.enqueueIfPending(this@CitraApplication)
            } catch (_: Exception) {}
        }
    }

    override fun newImageLoader(): ImageLoader {
        val hasInternetPermission = ContextCompat.checkSelfPermission(
            this,
            android.Manifest.permission.INTERNET
        ) == PackageManager.PERMISSION_GRANTED

        val isLite = DevicePerformanceHelper.isLiteModeActive(this)
        val memoryPercent = DevicePerformanceHelper.recommendedCoilMemoryPercent(this)
        val diskBytes = DevicePerformanceHelper.recommendedCoilDiskCacheBytes(this)

        val builder = ImageLoader.Builder(this)
            .respectCacheHeaders(false)
            .allowRgb565(true)
            .bitmapConfig(if (isLite) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(memoryPercent)
                    .weakReferencesEnabled(true)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("citra_image_cache"))
                    .maxSizeBytes(diskBytes)
                    .build()
            }
            .components {
                add(LiteModeImageInterceptor(this@CitraApplication))
                add(OfflineNetworkBlockingInterceptor(hasInternetPermission))
            }

        if (!hasInternetPermission) {
            builder.callFactory(OfflineBlockingCallFactory)
        }

        return builder.build()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        try {
            com.example.widget.CitraWidgetHelper.updateAllWidgets(this)
        } catch (_: Throwable) {}
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        ) {
            trimImageAndPreviewCaches(trimAll = level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        trimImageAndPreviewCaches(trimAll = true)
    }

    private fun trimImageAndPreviewCaches(trimAll: Boolean) {
        try {
            val loader = Coil.imageLoader(this)
            loader.memoryCache?.let { memCache ->
                if (trimAll) {
                    memCache.clear()
                } else {
                    memCache.trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
                }
            }
        } catch (_: Throwable) {}
        try {
            DocumentCardPreviewCache.trimMemory(clearAll = trimAll)
        } catch (_: Throwable) {}
    }
}

internal class LiteModeImageInterceptor(
    private val context: Context
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        if (!DevicePerformanceHelper.isLiteModeActive(context)) {
            return chain.proceed(chain.request)
        }
        val maxDim = DevicePerformanceHelper.LITE_MAX_IMAGE_DIMENSION_PX
        val curSize = chain.size
        val curW = (curSize.width as? Dimension.Pixels)?.px
        val curH = (curSize.height as? Dimension.Pixels)?.px

        val reqBuilder = chain.request.newBuilder()
            .allowRgb565(true)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .precision(Precision.INEXACT)

        if (curW == null || curH == null || curW > maxDim || curH > maxDim) {
            val targetW = curW?.coerceAtMost(maxDim) ?: maxDim
            val targetH = curH?.coerceAtMost(maxDim) ?: maxDim
            reqBuilder.size(targetW, targetH)
        }

        return chain.proceed(reqBuilder.build())
    }
}

internal class OfflineNetworkBlockingInterceptor(
    private val allowNetwork: Boolean
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        if (!allowNetwork && isRemoteImageData(chain.request.data)) {
            return ErrorResult(
                drawable = null,
                request = chain.request,
                throwable = IOException("Modo offline ativo: imagens remotas desativadas.")
            )
        }
        return chain.proceed(chain.request)
    }

    companion object {
        fun isRemoteImageData(data: Any?): Boolean {
            val raw = when (data) {
                is String -> data
                is android.net.Uri -> data.toString()
                else -> data?.toString() ?: return false
            }.trim()
            return raw.startsWith("http://", ignoreCase = true) ||
                raw.startsWith("https://", ignoreCase = true)
        }
    }
}

internal object OfflineBlockingCallFactory : Call.Factory {
    override fun newCall(request: Request): Call = OfflineBlockingCall(request)

    private class OfflineBlockingCall(
        private val req: Request
    ) : Call {
        @Volatile
        private var executed = false

        @Volatile
        private var canceled = false

        override fun request(): Request = req

        override fun execute(): Response {
            executed = true
            throw IOException("Modo offline: acesso à rede desativado.")
        }

        override fun enqueue(responseCallback: Callback) {
            executed = true
            responseCallback.onFailure(this, IOException("Modo offline: acesso à rede desativado."))
        }

        override fun cancel() {
            canceled = true
        }

        override fun isExecuted(): Boolean = executed

        override fun isCanceled(): Boolean = canceled

        override fun timeout(): Timeout = Timeout.NONE

        override fun clone(): Call = OfflineBlockingCall(req)
    }
}
