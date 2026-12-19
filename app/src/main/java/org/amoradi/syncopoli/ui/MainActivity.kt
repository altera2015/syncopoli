package org.amoradi.syncopoli.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable

/** Screens, encoded as strings so the back stack survives rotation. */
sealed interface Screen {
    data object Home : Screen
    data object Settings : Screen
    data class Profile(val name: String) : Screen
    /** [name] null for a new profile; [copyOf] pre-fills a new profile from an existing one. */
    data class Edit(val name: String?, val copyOf: String? = null) : Screen
    data class Log(val name: String) : Screen

    fun encode(): String = when (this) {
        Home -> "home"
        Settings -> "settings"
        is Profile -> "profile\u0000$name"
        is Edit -> "edit\u0000${name.orEmpty()}\u0000${copyOf.orEmpty()}"
        is Log -> "log\u0000$name"
    }

    companion object {
        fun decode(s: String): Screen {
            val p = s.split('\u0000')
            return when (p[0]) {
                "settings" -> Settings
                "profile" -> Profile(p[1])
                "edit" -> Edit(p[1].ifEmpty { null }, p.getOrNull(2)?.ifEmpty { null })
                "log" -> Log(p[1])
                else -> Home
            }
        }
    }
}

class Navigator(val stack: MutableList<Screen>) {
    val current get() = stack.last()
    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    /** Replaces the top screen, e.g. after saving an edit. */
    fun replace(s: Screen) { stack[stack.lastIndex] = s }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { SyncopoliTheme { App() } }
    }
}

@Composable
private fun App() {
    val stack = rememberSaveable(
        saver = listSaver(save = { it.map(Screen::encode) }, restore = { it.map(Screen::decode).toMutableStateList() })
    ) { mutableStateListOf<Screen>(Screen.Home) }
    val nav = Navigator(stack)
    BackHandler(enabled = stack.size > 1) { nav.pop() }

    AnimatedContent(
        targetState = stack.size to stack.last(),
        transitionSpec = {
            val forward = targetState.first >= initialState.first
            val dir = if (forward) 1 else -1
            (slideInHorizontally(tween(250)) { it / 4 * dir } + fadeIn(tween(250))) togetherWith
                (slideOutHorizontally(tween(250)) { -it / 4 * dir } + fadeOut(tween(200)))
        },
        label = "screens",
    ) { (_, screen) ->
        when (screen) {
            Screen.Home -> HomeScreen(nav)
            Screen.Settings -> SettingsScreen(nav)
            is Screen.Profile -> ProfileScreen(nav, screen.name)
            is Screen.Edit -> EditProfileScreen(nav, screen.name, screen.copyOf)
            is Screen.Log -> LogScreen(nav, screen.name)
        }
    }
}

private fun <T> List<T>.toMutableStateList() = mutableStateListOf<T>().also { it.addAll(this) }
