package com.damascusproperty.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.damascusproperty.app.DpiApp
import com.damascusproperty.app.data.AlertEntity
import com.damascusproperty.app.data.AppSettings
import com.damascusproperty.app.data.Card
import com.damascusproperty.app.data.CompareEntity
import com.damascusproperty.app.data.DataStats
import com.damascusproperty.app.data.FavoriteEntity
import com.damascusproperty.app.data.GitHubAdmin
import com.damascusproperty.app.data.HistoryEntity
import com.damascusproperty.app.data.Market
import com.damascusproperty.app.data.Meta
import com.damascusproperty.app.data.PropertyDetail
import com.damascusproperty.app.data.Review
import com.damascusproperty.app.data.SavedSearchEntity
import com.damascusproperty.app.data.SyncResult
import com.damascusproperty.app.domain.Filters
import com.damascusproperty.app.domain.Geo
import com.damascusproperty.app.domain.SearchEngine
import com.damascusproperty.app.domain.SearchSpec
import com.damascusproperty.app.domain.SortMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val dpi = app as DpiApp
    val repo = dpi.repo
    val lex = dpi.lexicon
    private val dao = repo.dao

    val geo: StateFlow<Geo> = repo.geo.stateIn(viewModelScope, SharingStarted.Eagerly, Geo.parse(dpi.assetGeo))
    val cards: StateFlow<List<Card>> = repo.cards.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val meta: StateFlow<Meta?> = repo.meta.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val market: StateFlow<Market?> = repo.market.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val review: StateFlow<Review?> = repo.review.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val stats: StateFlow<DataStats?> = repo.stats.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val settings: StateFlow<AppSettings?> = repo.settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val favorites: StateFlow<List<FavoriteEntity>> = dao.observeFavorites().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val saved: StateFlow<List<SavedSearchEntity>> = dao.observeSaved().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val history: StateFlow<List<HistoryEntity>> = dao.observeHistory().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val alerts: StateFlow<List<AlertEntity>> = dao.observeAlerts().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val compare: StateFlow<List<CompareEntity>> = dao.observeCompare().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val fx: Double? get() = meta.value?.fx?.sypNewPerUsd
    val engine: StateFlow<SearchEngine> = geo.map { SearchEngine(it, lex) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchEngine(geo.value, lex))

    val syncing = MutableStateFlow(false)
    val syncError = MutableStateFlow<String?>(null)
    val loaded = MutableStateFlow(false)

    val search = MutableStateFlow(SearchSpec())

    @OptIn(FlowPreview::class)
    val results: StateFlow<List<Card>?> = combine(cards, search.debounce(120), engine, meta) { all, s, e, m ->
        e.resetIndex()
        e.search(all, s, m?.fx?.sypNewPerUsd)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val byId: StateFlow<Map<String, Card>> = cards.map { l -> l.associateBy { it.id } }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    init {
        viewModelScope.launch {
            repo.allCards()
            loaded.value = true
            val st = repo.settings.current()
            search.value = search.value.copy(filters = search.value.filters.copy(currency = st.currency))
            if (System.currentTimeMillis() - st.lastSync > 10 * 60_000) refresh()
        }
    }

    fun refreshIfStale() = viewModelScope.launch {
        if (System.currentTimeMillis() - repo.settings.current().lastSync > 10 * 60_000) refresh()
    }

    fun refresh(force: Boolean = false) {
        if (syncing.value) return
        viewModelScope.launch {
            syncing.value = true
            when (val r = repo.sync(force)) {
                is SyncResult.Failed -> syncError.value = r.message
                else -> syncError.value = null
            }
            syncing.value = false
        }
    }

    // ---------------- search
    fun setQuery(q: String) { search.value = search.value.copy(query = q) }
    fun setFilters(f: Filters) { search.value = search.value.copy(filters = f) }
    fun setSort(s: SortMode) { search.value = search.value.copy(sort = s) }
    fun searchWith(spec: SearchSpec) {
        val cur = settings.value?.currency ?: "USD"
        search.value = spec.copy(filters = spec.filters.copy(currency = spec.filters.currency.ifEmpty { cur }))
    }

    fun remember(spec: SearchSpec, label: String) = viewModelScope.launch {
        if (spec.query.isBlank() && spec.filters.count == 0) return@launch
        val js = repo.specJson(spec)
        dao.deleteHistorySpec(js)
        dao.putHistory(HistoryEntity(label = label, spec = js, at = System.currentTimeMillis()))
    }

    fun saveSearch(name: String, spec: SearchSpec, alert: Boolean) = viewModelScope.launch {
        dao.putSaved(SavedSearchEntity(name = name, spec = repo.specJson(spec), alert = alert, createdAt = System.currentTimeMillis()))
        if (alert) repo.settings.setNotify(true)
    }

    fun updateSaved(s: SavedSearchEntity) = viewModelScope.launch { dao.putSaved(s) }
    fun deleteSaved(id: Long) = viewModelScope.launch { dao.deleteSaved(id) }
    fun clearHistory() = viewModelScope.launch { dao.clearHistory() }
    fun clearAlerts() = viewModelScope.launch { dao.clearAlerts() }

    // ---------------- favorites & compare
    fun isFavorite(id: String) = favorites.value.any { it.id == id }
    fun toggleFavorite(c: Card) = viewModelScope.launch {
        if (isFavorite(c.id)) dao.deleteFavorite(c.id)
        else dao.putFavorite(FavoriteEntity(c.id, System.currentTimeMillis(), c.usd, c.ads, c.updated, c.pmin, c.pmax))
    }

    fun toggleFavoriteId(id: String) = viewModelScope.launch { dao.deleteFavorite(id) }

    fun inCompare(id: String) = compare.value.any { it.id == id }
    fun toggleCompare(id: String) = viewModelScope.launch {
        if (inCompare(id)) dao.deleteCompare(id) else if (compare.value.size < 4) dao.putCompare(CompareEntity(id, System.currentTimeMillis()))
    }
    fun clearCompare() = viewModelScope.launch { dao.clearCompare() }

    suspend fun detail(id: String, refresh: Boolean = false): PropertyDetail? = repo.detail(id, refresh)

    // ---------------- settings
    fun setLang(v: String) = viewModelScope.launch { repo.settings.setLang(v) }
    fun setTheme(v: String) = viewModelScope.launch { repo.settings.setTheme(v) }
    fun setNotify(v: Boolean) = viewModelScope.launch { repo.settings.setNotify(v) }
    fun setCurrency(v: String) = viewModelScope.launch {
        repo.settings.setCurrency(v)
        search.value = search.value.copy(filters = search.value.filters.copy(currency = v, minPrice = null, maxPrice = null))
    }

    // ---------------- admin
    val adminBusy = MutableStateFlow(false)
    val adminMsg = MutableStateFlow<String?>(null)

    fun admin(): GitHubAdmin? = settings.value?.adminToken?.takeIf { it.isNotBlank() }?.let { GitHubAdmin(repo.http, it) }

    fun login(token: String, done: (String?) -> Unit) = viewModelScope.launch {
        adminBusy.value = true
        try {
            val user = GitHubAdmin(repo.http, token.trim()).verify()
            repo.settings.setAdmin(token.trim(), user)
            repo.refreshAdminData()
            done(null)
        } catch (e: Exception) {
            done(e.message ?: "error")
        }
        adminBusy.value = false
    }

    fun logout() = viewModelScope.launch { repo.settings.setAdmin("", "") }

    fun refreshAdmin() = viewModelScope.launch {
        adminBusy.value = true
        repo.refreshAdminData()?.let { adminMsg.value = it }
        adminBusy.value = false
    }

    /** Runs one admin change (a commit) and reports the result. */
    fun adminDo(okText: String, block: suspend (GitHubAdmin) -> Unit) = viewModelScope.launch {
        val a = admin() ?: run { adminMsg.value = "Not signed in"; return@launch }
        adminBusy.value = true
        try {
            block(a)
            adminMsg.value = okText
        } catch (e: Exception) {
            adminMsg.value = e.message ?: "error"
        }
        adminBusy.value = false
    }
}
