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
import com.flashlink.app.ui.screens.HomeScreen
import com.flashlink.app.ui.screens.PairScreen
import com.flashlink.app.ui.screens.QrScannerScreen
import com.flashlink.app.ui.screens.SettingsScreen

private object Routes {
    const val Home = "home"
    const val Pair = "pair"
    const val Scanner = "scanner"
    const val Settings = "settings"
    const val Chat = "chat/{peerId}"

    fun chat(peerId: String) = "chat/$peerId"
}

@Composable
fun FlashLinkApp(
    repository: AppRepository,
    initialPairCode: String? = null,
    initialPeerId: String? = null,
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

    LaunchedEffect(initialPeerId, peerNavigationVersion) {
        val peerId = initialPeerId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        if (repository.peers.value.none { it.id == peerId }) return@LaunchedEffect
        navController.navigate(Routes.chat(peerId)) {
            launchSingleTop = true
        }
    }

    NavHost(
        navController = navController,
        startDestination = Routes.Home,
    ) {
        composable(Routes.Home) {
            HomeScreen(
                repository = repository,
                onOpenPeer = { peerId -> navController.navigate(Routes.chat(peerId)) },
                onPairDevice = { navController.navigate(Routes.Pair) },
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
            arguments = listOf(navArgument("peerId") { type = NavType.StringType }),
        ) { entry ->
            val peerId = entry.arguments?.getString("peerId").orEmpty()
            ChatScreen(
                repository = repository,
                peerId = peerId,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
