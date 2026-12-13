package io.github.ryutasu.kotonoha.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import android.net.Uri
import io.github.ryutasu.kotonoha.ui.about.AboutScreen
import io.github.ryutasu.kotonoha.ui.exam.ExamScreen
import io.github.ryutasu.kotonoha.ui.grammar.GrammarDetailScreen
import io.github.ryutasu.kotonoha.ui.grammar.GrammarListScreen
import io.github.ryutasu.kotonoha.ui.grammar.GrammarStudyScreen
import io.github.ryutasu.kotonoha.ui.kanji.KanjiListScreen
import io.github.ryutasu.kotonoha.ui.kanji.KanjiScreen
import io.github.ryutasu.kotonoha.ui.components.Icons
import io.github.ryutasu.kotonoha.ui.library.LibraryScreen
import io.github.ryutasu.kotonoha.ui.practice.PracticeListScreen
import io.github.ryutasu.kotonoha.ui.practice.PracticeSessionScreen
import io.github.ryutasu.kotonoha.ui.review.ReviewScreen
import io.github.ryutasu.kotonoha.ui.settings.SettingsScreen
import io.github.ryutasu.kotonoha.ui.synonym.SynonymDetailScreen
import io.github.ryutasu.kotonoha.ui.synonym.SynonymListScreen
import io.github.ryutasu.kotonoha.ui.theme.Kc
import io.github.ryutasu.kotonoha.ui.today.TodayScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("today", "今日", Icons.Leaf),
    Tab("library", "書庫", Icons.Books),
    Tab("settings", "我的", Icons.Person),
)

@Composable
fun KotonohaNavHost() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    Scaffold(
        containerColor = Kc.Paper,
        bottomBar = {
            if (route == null || tabs.any { it.route == route }) {
                Column {
                    HorizontalDivider(color = Kc.Line)
                    NavigationBar(containerColor = Kc.Card) {
                        for (tab in tabs) {
                            NavigationBarItem(
                                selected = route == tab.route,
                                onClick = {
                                    nav.navigate(tab.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Kc.Leaf,
                                    selectedTextColor = Kc.Leaf,
                                    indicatorColor = Kc.LeafTint,
                                    unselectedIconColor = Kc.Muted,
                                    unselectedTextColor = Kc.Muted,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = "today", modifier = Modifier.padding(padding)) {
            composable("today") {
                TodayScreen(
                    onStartReview = { nav.navigate("review") },
                    onOpenLibrary = { nav.navigate("library") },
                    onOpenKanjiList = { nav.navigate("kanji-list") },
                    onStartGrammar = { nav.navigate("grammar") },
                    onOpenGrammarList = { nav.navigate("grammar-list") },
                    onOpenPractice = { nav.navigate("practice") },
                    onOpenSynonyms = { nav.navigate("synonym-list") },
                )
            }
            composable("review") {
                ReviewScreen(
                    onClose = { nav.popBackStack() },
                    onOpenKanji = { nav.navigate("kanji/${Uri.encode(it)}") },
                    onOpenSynonym = { pack, key -> nav.navigate("synonym/${Uri.encode(pack)}/${Uri.encode(key)}") },
                )
            }
            composable("synonym-list") {
                SynonymListScreen(onBack = { nav.popBackStack() }, onOpen = { pack, key -> nav.navigate("synonym/${Uri.encode(pack)}/${Uri.encode(key)}") })
            }
            composable("synonym/{pack}/{key}") { SynonymDetailScreen(onBack = { nav.popBackStack() }) }
            composable("library") { LibraryScreen(onOpenAbout = { nav.navigate("about") }) }
            composable("settings") { SettingsScreen(onOpenAbout = { nav.navigate("about") }) }
            composable("kanji-list") {
                KanjiListScreen(onBack = { nav.popBackStack() }, onOpenKanji = { nav.navigate("kanji/${Uri.encode(it)}") })
            }
            composable("grammar") { GrammarStudyScreen(onClose = { nav.popBackStack() }) }
            composable("grammar-list") {
                GrammarListScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate("grammar/${Uri.encode(it)}") })
            }
            composable("grammar/{key}") { GrammarDetailScreen(onBack = { nav.popBackStack() }) }
            composable("kanji/{literal}") { KanjiScreen(onBack = { nav.popBackStack() }) }
            composable("practice") {
                PracticeListScreen(
                    onBack = { nav.popBackStack() },
                    onStart = { group, wrongOnly -> nav.navigate("practice/${if (wrongOnly) "wrong" else "all"}/${Uri.encode(group)}") },
                    onOpenExam = { nav.navigate("exam/${Uri.encode(it)}") },
                )
            }
            composable("exam/{exam}") { ExamScreen(onClose = { nav.popBackStack() }, onPracticeWrong = { nav.navigate("practice/exam/$it") }) }
            composable("practice/{mode}/{group}") { PracticeSessionScreen(onClose = { nav.popBackStack() }) }
            composable("about") { AboutScreen(onBack = { nav.popBackStack() }) }
        }
    }
}
