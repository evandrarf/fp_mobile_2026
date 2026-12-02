package com.example.berbagibarang.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.berbagibarang.ui.chat.ChatListScreen
import com.example.berbagibarang.ui.chat.ChatRoomScreen
import com.example.berbagibarang.ui.detail.ItemDetailScreen
import com.example.berbagibarang.ui.donate.DonateScreen
import com.example.berbagibarang.ui.home.HomeScreen
import com.example.berbagibarang.ui.map.MapScreen
import com.example.berbagibarang.ui.profile.ProfileScreen
import com.example.berbagibarang.ui.search.VisualSearchScreen

private const val ROUTE_ITEM_DETAIL = "item_detail/{itemId}"
private const val ROUTE_CHAT_LIST = "chat_list"
private const val ROUTE_CHAT_ROOM = "chat_room/{roomId}"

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
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        tabs.forEach { t ->
                            val selected = current == t.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    nav.navigate(t.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(t.icon, contentDescription = t.label) },
                                label = {
                                    Text(
                                        text = t.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding())
        ) {
            composable("home") {
                HomeScreen(
                    onItemClick = { itemId -> nav.navigate("item_detail/$itemId") },
                    onChatClick = { nav.navigate(ROUTE_CHAT_LIST) }
                )
            }
            composable("map") {
                MapScreen(onItemClick = { itemId -> nav.navigate("item_detail/$itemId") })
            }
            composable("donate") { DonateScreen() }
            composable("search") {
                VisualSearchScreen(onItemClick = { itemId -> nav.navigate("item_detail/$itemId") })
            }
            composable("profile") {
                ProfileScreen(onOpenChats = { nav.navigate(ROUTE_CHAT_LIST) })
            }
            composable(
                route = ROUTE_ITEM_DETAIL,
                arguments = listOf(navArgument("itemId") { type = NavType.StringType })
            ) { entry ->
                val itemId = entry.arguments?.getString("itemId").orEmpty()
                ItemDetailScreen(
                    itemId = itemId,
                    onBack = { nav.popBackStack() },
                    onOpenChatRoom = { roomId -> nav.navigate("chat_room/$roomId") },
                    onOpenChatList = { nav.navigate(ROUTE_CHAT_LIST) }
                )
            }
            composable(ROUTE_CHAT_LIST) {
                ChatListScreen(
                    onBack = { nav.popBackStack() },
                    onRoomClick = { roomId -> nav.navigate("chat_room/$roomId") }
                )
            }
            composable(
                route = ROUTE_CHAT_ROOM,
                arguments = listOf(navArgument("roomId") { type = NavType.StringType })
            ) { entry ->
                val roomId = entry.arguments?.getString("roomId").orEmpty()
                ChatRoomScreen(
                    roomId = roomId,
                    onBack = { nav.popBackStack() }
                )
            }
        }
    }
}
