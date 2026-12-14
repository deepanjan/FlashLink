package com.flashlink.app.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.flashlink.app.data.AppRepository
import com.flashlink.app.data.PairingCodec
import com.flashlink.app.ui.screens.ChatScreen
import com.flashlink.app.ui.screens.GroupCreateScreen
import com.flashlink.app.ui.screens.HomeScreen
import com.flashlink.app.ui.screens.PairScreen
import com.flashlink.app.ui.screens.QrScannerScreen
import com.flashlink.app.ui.screens.SettingsScreen

private object Routes {
    const val Home = "home"
    const val Pair = "pair"
    const val Scanner = "scanner"
    const val Settings = "settings"
    const val NewGroup = "group/new"
    const val Chat = "chat/{conversationId}"

    fun chat(conversationId: String) = "chat/$conversationId"
}

@Composable
fun FlashLinkApp(
    repository: AppRepository,
    initialPairCode: String? = null,
    initialConversationId: String? = null,
    peerNavigationVersion: Int = 0,
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    LaunchedEffect(initialPairCode) {
        if (initialPairCode.isNullOrBlank()) return@LaunchedEffect
        runCatching {
            repository.addPeer(PairingCodec.decode(initialPairCode))
        }.onSuccess {
            Toast.makeText(context, "Friend paired", Toast.LENGTH_SHORT).show()
            navController.navigate(Routes.Home) {
                popUpTo(Routes.Home) { inclusive = true }
                launchSingleTop = true
            }
        }.onFailure { error ->
            Toast.makeText(
                context,
                error.message ?: "That pairing code is not valid",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    LaunchedEffect(initialConversationId, peerNavigationVersion) {
        val conversationId = initialConversationId?.takeIf { it.isNotBlank() }
            ?: return@LaunchedEffect
        if (!repository.isConversation(conversationId)) return@LaunchedEffect
        navController.navigate(Routes.chat(conversationId)) {
            launchSingleTop = true
        }
    }

    // The artwork of the theme sits behind every screen, so the free space
    // around the cards is filled with a drawing of the village.
    NinjaBackdrop {
        NavHost(
            navController = navController,
            startDestination = Routes.Home,
        ) {
            composable(Routes.Home) {
                HomeScreen(
                    repository = repository,
                    onOpenConversation = { conversationId ->
                        navController.navigate(Routes.chat(conversationId))
                    },
                    onPairDevice = { navController.navigate(Routes.Pair) },
                    onCreateGroup = { navController.navigate(Routes.NewGroup) },
                    onOpenSettings = { navController.navigate(Routes.Settings) },
                )
            }

            composable(Routes.Settings) {
                SettingsScreen(
                    repository = repository,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(Routes.Pair) {
                PairScreen(
                    repository = repository,
                    onBack = { navController.popBackStack() },
                    onScanQr = { navController.navigate(Routes.Scanner) },
                )
            }

            composable(Routes.NewGroup) {
                GroupCreateScreen(
                    repository = repository,
                    onBack = { navController.popBackStack() },
                    onGroupCreated = { groupId ->
                        navController.navigate(Routes.chat(groupId)) {
                            popUpTo(Routes.NewGroup) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable(Routes.Scanner) {
                QrScannerScreen(
                    onBack = { navController.popBackStack() },
                    onCodeScanned = { code ->
                        runCatching {
                            repository.addPeer(PairingCodec.decode(code))
                        }.onSuccess {
                            navController.popBackStack(Routes.Home, false)
                        }.onFailure { error ->
                            navController.popBackStack()
                            Toast.makeText(
                                context,
                                error.message ?: "That QR code is not a FlashLink pairing code",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    },
                )
            }

            composable(
                route = Routes.Chat,
                arguments = listOf(navArgument("conversationId") { type = NavType.StringType }),
            ) { entry ->
                val conversationId = entry.arguments?.getString("conversationId").orEmpty()
                ChatScreen(
                    repository = repository,
                    conversationId = conversationId,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
