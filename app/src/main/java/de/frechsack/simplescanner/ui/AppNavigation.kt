package de.frechsack.simplescanner.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

@Composable
fun AppNavigation() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "list") {
        composable("list") {
            DocumentListScreen(onOpen = { nav.navigate("editor/$it") })
        }
        composable(
            route = "editor/{docId}",
            arguments = listOf(navArgument("docId") { type = NavType.LongType }),
        ) { entry ->
            EditorScreen(docId = entry.arguments!!.getLong("docId"), onBack = { nav.popBackStack() })
        }
    }
}
