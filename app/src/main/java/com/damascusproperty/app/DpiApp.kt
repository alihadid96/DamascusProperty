package com.damascusproperty.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.damascusproperty.app.data.Repository
import com.damascusproperty.app.domain.Lexicon
import com.damascusproperty.app.work.SyncWorker
import org.osmdroid.config.Configuration
import java.io.File

class DpiApp : Application() {
    val assetGeo: String by lazy { assets.open("geo.json").bufferedReader(Charsets.UTF_8).use { it.readText() } }
    val lexicon: Lexicon by lazy { assets.open("lexicon.json").bufferedReader(Charsets.UTF_8).use { Lexicon.parse(it.readText()) } }
    val repo: Repository by lazy { Repository(this, assetGeo) }

    override fun onCreate() {
        super.onCreate()
        Configuration.getInstance().apply {
            userAgentValue = "$packageName/${BuildConfig.VERSION_NAME}"
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Property alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Price drops, new ads for saved properties and saved-search matches"
            })
        }
        SyncWorker.schedule(this)
    }

    companion object {
        const val CHANNEL = "property_alerts"
    }
}
