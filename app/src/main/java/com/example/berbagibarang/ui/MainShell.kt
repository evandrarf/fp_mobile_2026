package com.example.berbagibarang.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
    Tab("home", "Beranda", Icons.Outlined.Home),
    Tab("map", "Peta", Icons.Outlined.Map),
    Tab("donate", "Donasi", Icons.Outlined.AddCircleOutline),
    Tab("search", "Cari Foto", Icons.Outlined.ImageSearch),
    Tab("profile", "Profil", Icons.Outlined.Person)
)

@Composable
fun MainShell() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    val showBottomBar = tabs.any { it.route == current }

    fun navigateToTab(route: String) {
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        NavHost(
            navController = nav,
            startDestination = "home",
            modifier = Modifier.fillMaxSize()
        ) {
            composable("home") {
                HomeScreen(
                    onItemClick = { itemId -> nav.navigate("item_detail/$itemId") },
                    onChatClick = { nav.navigate(ROUTE_CHAT_LIST) },
                    onOpenMap = { navigateToTab("map") }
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

        // Signature Floating White Pill Navigation Bar (Ronas IT Dribbble style)
        if (showBottomBar) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .fillMaxWidth()
                    .height(64.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEach { t ->
                        val selected = current == t.route
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                                )
                                .clickable { navigateToTab(t.route) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = t.icon,
                                contentDescription = t.label,
                                tint = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(23.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
