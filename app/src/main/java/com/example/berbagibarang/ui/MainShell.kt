package com.example.berbagibarang.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.berbagibarang.ui.detail.ItemDetailScreen
import com.example.berbagibarang.ui.donate.DonateScreen
import com.example.berbagibarang.ui.home.HomeScreen
import com.example.berbagibarang.ui.map.MapScreen
import com.example.berbagibarang.ui.profile.ProfileScreen
import com.example.berbagibarang.ui.search.VisualSearchScreen

private const val ROUTE_ITEM_DETAIL = "item_detail/{itemId}"

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Beranda", Icons.Default.Home),
    Tab("map", "Peta", Icons.Default.Map),
    Tab("donate", "Donasi", Icons.Default.AddCircle),
    Tab("search", "Cari Foto", Icons.Default.ImageSearch),
    Tab("profile", "Profil", Icons.Default.Person)
)

@Composable
fun MainShell() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    val showBottomBar = tabs.any { it.route == current }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    tabs.forEach { t ->
                        NavigationBarItem(
                            selected = current == t.route,
                            onClick = {
                                nav.navigate(t.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(t.icon, contentDescription = t.label) },
                            label = { Text(t.label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
            composable("home") {
                HomeScreen(onItemClick = { itemId -> nav.navigate("item_detail/$itemId") })
            }
            composable("map") {
                MapScreen(onItemClick = { itemId -> nav.navigate("item_detail/$itemId") })
            }
            composable("donate") { DonateScreen() }
            composable("search") { VisualSearchScreen() }
            composable("profile") { ProfileScreen() }
            composable(
                route = ROUTE_ITEM_DETAIL,
                arguments = listOf(navArgument("itemId") { type = NavType.StringType })
            ) { entry ->
                val itemId = entry.arguments?.getString("itemId").orEmpty()
                ItemDetailScreen(
                    itemId = itemId,
                    onBack = { nav.popBackStack() }
                )
            }
        }
    }
}