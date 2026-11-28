package com.damascusproperty.app.work

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.damascusproperty.app.DpiApp
import com.damascusproperty.app.MainActivity
import com.damascusproperty.app.R
import com.damascusproperty.app.data.AlertEntity
import com.damascusproperty.app.data.Card
import com.damascusproperty.app.data.FavoriteEntity
import com.damascusproperty.app.data.SyncResult
import com.damascusproperty.app.domain.Geo
import com.damascusproperty.app.domain.SearchEngine
import com.damascusproperty.app.ui.Str
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Background refresh. Alerts are matched on the phone against saved properties
 *  and saved searches: no account and no push token are needed. */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as DpiApp
        val repo = app.repo
        val r = repo.sync()
        if (r is SyncResult.Failed) return if (runAttemptCount < 2) Result.retry() else Result.success()
        val st = repo.settings.current()
        val cards = repo.allCards()
        val byId = cards.associateBy { it.id }
        val known = repo.settings.knownIds()
        val ids = cards.map { it.id }.toSet()
        repo.settings.setKnownIds(ids)
        val s = Str(st.lang != "en")
        val alerts = mutableListOf<AlertEntity>()
        val now = System.currentTimeMillis()
        // saved properties
        val favs = repo.dao.favorites()
        val newIds = if (known == null) emptySet() else ids - known
        for (f in favs) {
            val c = byId[f.id] ?: continue
            val title = c.title ?: s.t("Saved property", "عقار محفوظ")
            if (f.lastUsd != null && c.usd != null && c.usd < f.lastUsd - 1) {
                alerts += AlertEntity(at = now, kind = "price_drop", title = s.t("Price dropped", "انخفض السعر"),
                    body = "$title: ${s.money(f.lastUsd, "USD")} → ${s.money(c.usd, "USD")}", propertyId = c.id)
            }
            if (c.ads > f.lastAds) {
                alerts += AlertEntity(at = now, kind = "new_ad", title = s.t("New ad for a saved property", "إعلان جديد لعقار محفوظ"),
                    body = s.t("$title now appears in ${c.ads} ads", "$title يظهر الآن في ${c.ads} إعلانات"), propertyId = c.id)
            }
            if (c.pmin != null && c.pmax != null && c.pmin != c.pmax && (f.lastMin != c.pmin || f.lastMax != c.pmax) && c.ads >= f.lastAds) {
                alerts += AlertEntity(at = now, kind = "other_price", title = s.t("Different price on another platform", "سعر مختلف على منصة أخرى"),
                    body = "$title: ${s.money(c.pmin, "USD")} – ${s.money(c.pmax, "USD")}", propertyId = c.id)
            }
            if (f.lastUpdated != null && c.updated != null && c.updated != f.lastUpdated && alerts.none { it.propertyId == c.id }) {
                alerts += AlertEntity(at = now, kind = "updated", title = s.t("Saved property updated", "تحديث عقار محفوظ"), body = title, propertyId = c.id)
            }
            // similar new properties
            val sim = cards.firstOrNull { o ->
                o.id in newIds && o.type == c.type && o.city == c.city && o.id != c.id &&
                    (c.area == null || o.area == null || kotlin.math.abs(o.area - c.area) <= 0.2 * c.area) &&
                    (c.usd == null || o.usd == null || kotlin.math.abs(o.usd - c.usd) <= 0.25 * c.usd)
            }
            if (sim != null) alerts += AlertEntity(at = now, kind = "similar", title = s.t("A similar property is available", "عقار مشابه متاح"),
                body = sim.title ?: "", propertyId = sim.id)
            repo.dao.putFavorite(FavoriteEntity(f.id, f.addedAt, c.usd, c.ads, c.updated, c.pmin, c.pmax))
        }
        // saved searches with alerts
        if (newIds.isNotEmpty()) {
            val geo = repo.geo.first()
            val engine = SearchEngine(geo, app.lexicon)
            val fx = repo.meta.first()?.fx?.sypNewPerUsd
            val fresh = cards.filter { it.id in newIds }
            for (sv in repo.dao.saved().filter { it.alert }) {
                val spec = repo.parseSpec(sv.spec) ?: continue
                val m = engine.search(fresh, spec, fx)
                if (m.isNotEmpty()) alerts += AlertEntity(at = now, kind = "saved_search",
                    title = s.t("${m.size} new for “${sv.name}”", "${m.size} جديد في «${sv.name}»"),
                    body = m.take(3).joinToString(" · ") { it.title ?: "" }, propertyId = if (m.size == 1) m[0].id else null)
            }
        }
        if (alerts.isNotEmpty()) {
            repo.dao.putAlerts(alerts)
            if (st.notify) notify(applicationContext, alerts, s)
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "feed-sync"

        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun notify(ctx: Context, alerts: List<AlertEntity>, s: Str) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val intent = Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (alerts.size == 1 && alerts[0].propertyId != null) putExtra(MainActivity.EXTRA_PROPERTY, alerts[0].propertyId)
                else putExtra(MainActivity.EXTRA_TAB, "alerts")
            }
            val pi = PendingIntent.getActivity(ctx, 1, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val title = if (alerts.size == 1) alerts[0].title else s.t("${alerts.size} property alerts", "${alerts.size} تنبيهات عقارية")
            val style = NotificationCompat.InboxStyle().also { st -> alerts.take(6).forEach { st.addLine(it.title + " · " + it.body) } }
            val n = NotificationCompat.Builder(ctx, DpiApp.CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(alerts[0].body)
                .setStyle(style)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(ctx).notify(2001, n)
        }
    }
}
