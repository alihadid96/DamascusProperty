package com.damascusproperty.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.damascusproperty.app.ui.LocalStr
import com.damascusproperty.app.ui.MainViewModel
import com.damascusproperty.app.ui.Str
import com.damascusproperty.app.ui.screens.AboutScreen
import com.damascusproperty.app.ui.screens.AdminAuditScreen
import com.damascusproperty.app.ui.screens.AdminEditScreen
import com.damascusproperty.app.ui.screens.AdminGeoScreen
import com.damascusproperty.app.ui.screens.AdminManualScreen
import com.damascusproperty.app.ui.screens.AdminReviewScreen
import com.damascusproperty.app.ui.screens.AdminScreen
import com.damascusproperty.app.ui.screens.AdminSourcesScreen
import com.damascusproperty.app.ui.screens.CompareScreen
import com.damascusproperty.app.ui.screens.DetailScreen
import com.damascusproperty.app.ui.screens.DuplicateScreen
import com.damascusproperty.app.ui.screens.FavoritesScreen
import com.damascusproperty.app.ui.screens.FiltersScreen
import com.damascusproperty.app.ui.screens.HomeScreen
import com.damascusproperty.app.ui.screens.MapScreen
import com.damascusproperty.app.ui.screens.MarketHome
import com.damascusproperty.app.ui.screens.MarketScreen
import com.damascusproperty.app.ui.screens.MoreScreen
import com.damascusproperty.app.ui.screens.PairScreen
import com.damascusproperty.app.ui.screens.RegionScreen
import com.damascusproperty.app.ui.screens.SearchScreen
import com.damascusproperty.app.ui.screens.SettingsScreen
import com.damascusproperty.app.ui.screens.SourcesScreen
import com.damascusproperty.app.ui.theme.DpiTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val pendingRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            val settings by vm.settings.collectAsState()
            val ar = (settings?.lang ?: "ar") != "en"
            DpiTheme(settings?.theme ?: "system") {
                CompositionLocalProvider(
                    LocalStr provides Str(ar),
                    LocalLayoutDirection provides if (ar) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    AppRoot(vm, pendingRoute)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.refreshIfStale()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i ?: return
        i.getStringExtra(EXTRA_PROPERTY)?.let { pendingRoute.value = "property/$it" }
        i.getStringExtra(EXTRA_TAB)?.let { pendingRoute.value = if (it == "alerts") "favorites?tab=3" else it }
        i.getStringExtra(EXTRA_ROUTE)?.let { pendingRoute.value = it }
    }

    companion object {
        const val EXTRA_PROPERTY = "property_id"
        const val EXTRA_TAB = "tab"
        const val EXTRA_ROUTE = "route"          // any route; FIRST / FIRST_MULTI are replaced (used by CI screenshots)
    }
}

private data class Tab(val route: String, val icon: ImageVector, val en: String, val ar: String)

private val tabs = listOf(
    Tab("home", Icons.Filled.Home, "Home", "الرئيسية"),
    Tab("search", Icons.Filled.Search, "Search", "البحث"),
    Tab("map", Icons.Filled.Map, "Map", "الخريطة"),
    Tab("compare", Icons.Filled.CompareArrows, "Compare", "المقارنة"),
    Tab("more", Icons.Filled.Menu, "More", "المزيد"),
)

private fun NavHostController.switchTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun AppRoot(vm: MainViewModel, pending: MutableState<String?>) {
    val s = LocalStr.current
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.substringBefore('?')
    val cards by vm.cards.collectAsState()

    fun go(r: String) {
        val base = r.substringBefore('?')
        if (tabs.any { it.route == base } && !r.contains('?')) nav.switchTab(base) else nav.navigate(r)
    }

    LaunchedEffect(pending.value, cards.isNotEmpty()) {
        var r = pending.value ?: return@LaunchedEffect
        if (r.contains("FIRST_MULTI")) {
            val id = cards.firstOrNull { it.ads > 1 }?.id ?: cards.firstOrNull()?.id ?: return@LaunchedEffect
            r = r.replace("FIRST_MULTI", id)
        }
        if (r.contains("FIRST")) {
            val id = cards.firstOrNull { it.img != null }?.id ?: cards.firstOrNull()?.id ?: return@LaunchedEffect
            r = r.replace("FIRST", id)
        }
        pending.value = null
        go(r)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (route in tabs.map { it.route }) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = route == t.route,
                        onClick = { if (route != t.route) nav.switchTab(t.route) },
                        icon = { Icon(t.icon, null) },
                        label = { Text(s.t(t.en, t.ar), maxLines = 1) },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            val back: () -> Unit = { nav.popBackStack() }
            NavHost(nav, startDestination = "home") {
                composable("home") { HomeScreen(vm, ::go, openSearch = { nav.switchTab("search") }) }
                composable("search") { SearchScreen(vm, ::go) }
                composable("filters") { FiltersScreen(vm, back) }
                composable("map?focus={focus}", arguments = listOf(navArgument("focus") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                    MapScreen(vm, e.arguments?.getString("focus"), ::go)
                }
                composable("compare?locs={locs}", arguments = listOf(navArgument("locs") { type = NavType.StringType; nullable = true; defaultValue = null })) { e ->
                    CompareScreen(vm, e.arguments?.getString("locs")?.split(',')?.filter { it.isNotBlank() } ?: emptyList(), ::go)
                }
                composable("more") { MoreScreen(vm, ::go) }
                composable("property/{id}") { e -> DetailScreen(vm, e.arguments?.getString("id") ?: "", ::go, back) }
                composable("dups/{id}") { e -> DuplicateScreen(vm, e.arguments?.getString("id") ?: "", ::go, back) }
                composable("pair/{a}/{b}") { e -> PairScreen(vm, e.arguments?.getString("a") ?: "", e.arguments?.getString("b") ?: "", ::go, back) }
                composable("region/{gov}") { e -> RegionScreen(vm, e.arguments?.getString("gov") ?: "damascus", ::go, back) }
                composable("market/{key}") { e -> MarketScreen(vm, e.arguments?.getString("key") ?: "gov:damascus", ::go, back) }
                composable("marketHome") { MarketHome(vm, ::go, back) }
                composable("favorites?tab={tab}", arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })) { e ->
                    FavoritesScreen(vm, ::go, back, e.arguments?.getInt("tab") ?: 0)
                }
                composable("settings") { SettingsScreen(vm, back) }
                composable("sources") { SourcesScreen(vm, back) }
                composable("about") { AboutScreen(back) }
                composable("admin") { AdminScreen(vm, ::go, back) }
                composable("adminReview") { AdminReviewScreen(vm, ::go, back) }
                composable("adminSources") { AdminSourcesScreen(vm, back) }
                composable("adminGeo") { AdminGeoScreen(vm, back) }
                composable("adminManual") { AdminManualScreen(vm, back) }
                composable("adminAudit") { AdminAuditScreen(vm, back) }
                composable("adminEdit/{id}") { e -> AdminEditScreen(vm, e.arguments?.getString("id") ?: "", back) }
            }
        }
    }
}
