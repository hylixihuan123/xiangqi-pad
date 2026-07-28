package com.sojourners.xiangqi.ui.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.sojourners.xiangqi.ui.bookmanage.BookManageScreen
import com.sojourners.xiangqi.ui.game.GameScreen
import com.sojourners.xiangqi.ui.enginemanage.EngineManageScreen
import com.sojourners.xiangqi.ui.bookeditor.BoardEditScreen
import com.sojourners.xiangqi.ui.manual.ManualListScreen
import com.sojourners.xiangqi.ui.settings.SettingsScreen
import com.sojourners.xiangqi.ui.study.StudyTreeScreen

object Routes {
    const val GAME = "game"
    const val ENGINE_MANAGE = "engine_manage"
    const val BOARD_EDIT = "board_edit"
    const val MANUAL_LIST = "manual_list?path={path}&target={target}"
    const val SETTINGS = "settings"
    const val BOOK_MANAGE = "book_manage"
    const val STUDY_TREE = "study_tree/{recordId}"

    fun manualList(path: String = "", target: String = "study"): String {
        return "manual_list?path=${Uri.encode(path)}&target=$target"
    }
}

@Composable
fun XiangqiNavHost() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Routes.GAME
    ) {
        composable(Routes.GAME) { backStackEntry ->
            val editedFen by backStackEntry.savedStateHandle
                .getStateFlow("edited_fen", "")
                .collectAsState()
            val selectedRecordId by backStackEntry.savedStateHandle
                .getStateFlow("selected_record_id", 0L)
                .collectAsState()

            LaunchedEffect(editedFen) {
                if (editedFen.isNotEmpty()) {
                    backStackEntry.savedStateHandle.remove<String>("edited_fen")
                }
            }

            GameScreen(
                onNavigateToEngineManage = { navController.navigate(Routes.ENGINE_MANAGE) },
                onNavigateToBoardEdit = { fen ->
                    navController.currentBackStackEntry
                        ?.savedStateHandle
                        ?.set("initial_fen", fen)
                    navController.navigate(Routes.BOARD_EDIT)
                },
                onNavigateToManualList = { path -> navController.navigate(Routes.manualList(path, "game")) },  // 打开按钮 → 棋谱列表
                onNavigateToStudyTree = { navController.navigate("study_tree/0") },  // 博士帽按钮 → 直接进入空棋盘
                onNavigateToSettings = { navController.navigate(Routes.SETTINGS) },
                editedFen = editedFen,
                selectedRecordId = selectedRecordId,
                onRecordLoaded = {
                    backStackEntry.savedStateHandle.remove<Long>("selected_record_id")
                }
            )
        }
        composable(Routes.ENGINE_MANAGE) {
            EngineManageScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.BOARD_EDIT) { backStackEntry ->
            val initialFen = navController.previousBackStackEntry
                ?.savedStateHandle
                ?.get<String>("initial_fen") ?: ""

            BoardEditScreen(
                onBack = {
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.remove<String>("initial_fen")
                    navController.popBackStack()
                },
                onDone = { fen ->
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.remove<String>("initial_fen")
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set("edited_fen", fen)
                    navController.popBackStack()
                },
                initialFen = initialFen
            )
        }
        composable(
            route = Routes.MANUAL_LIST,
            arguments = listOf(
                navArgument("path") { type = NavType.StringType; defaultValue = "" },
                navArgument("target") { type = NavType.StringType; defaultValue = "study" }
            )
        ) { backStackEntry ->
            val target = backStackEntry.arguments?.getString("target") ?: "study"
            ManualListScreen(
                onBack = { navController.popBackStack() },
                onRecordClick = { recordId ->
                    if (target == "game") {
                        navController.getBackStackEntry(Routes.GAME)
                            .savedStateHandle
                            .set("selected_record_id", recordId)
                        navController.popBackStack(Routes.GAME, inclusive = false)
                    } else {
                        navController.navigate("study_tree/$recordId")
                    }
                },
                initialPath = backStackEntry.arguments?.getString("path") ?: ""
            )
        }
        composable(
            route = Routes.STUDY_TREE,
            arguments = listOf(navArgument("recordId") { type = NavType.LongType; defaultValue = 0L })
        ) { backStackEntry ->
            val recordId = backStackEntry.arguments?.getLong("recordId") ?: 0L
            StudyTreeScreen(
                recordId = recordId,
                onBack = { navController.popBackStack() },
                onBackHome = { navController.popBackStack(Routes.GAME, inclusive = false) },
                onNavigateToManualList = { path -> navController.navigate(Routes.manualList(path)) }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { navController.popBackStack() },
                onNavigateToEngineManage = { navController.navigate(Routes.ENGINE_MANAGE) },
                onNavigateToBookManage = { navController.navigate(Routes.BOOK_MANAGE) }
            )
        }
        composable(Routes.BOOK_MANAGE) {
            BookManageScreen(onBack = { navController.popBackStack() })
        }
    }
}
