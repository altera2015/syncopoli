package org.amoradi.syncopoli

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources

/**
 * Text for the user that is produced outside the UI (errors, checks), looked up in the app's
 * language only when it's shown. Keeps that code free of Context, so it stays testable on the JVM.
 */
sealed interface Msg {
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : Msg
    data class Plural(@PluralsRes val id: Int, val count: Int, val args: List<Any> = listOf(count)) : Msg
    /** Text that isn't ours to translate, such as a message from ssh or the system. */
    data class Raw(val text: String) : Msg

    fun resolve(context: Context): String = resolve(context.resources)

    fun resolve(res: Resources): String = when (this) {
        is Res -> res.getString(id, *args.toTypedArray())
        is Plural -> res.getQuantityString(id, count, *args.toTypedArray())
        is Raw -> text
    }

    companion object {
        fun of(@StringRes id: Int, vararg args: Any): Msg = Res(id, args.toList())
    }
}

@Composable
fun Msg.text(): String {
    return resolve(LocalResources.current)
}
