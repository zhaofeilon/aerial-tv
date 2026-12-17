package app.orchard.tv.cardesk

import android.content.Context
import android.content.SharedPreferences

/** 车机扩展设置的三个页面，从「个性化 → 车机扩展」进入。 */
enum class CarToolsPage(val title: String) {
    Tasks("自动任务"),
    Controls("车控快捷键"),
    Immersive("沉浸设置"),
}

/** CarDesk 迁移功能的私有偏好文件（不动 Aerial 的 settings 文件）。 */
object CardeskPrefs {
    private const val FILE = "cardesk_c11"

    fun of(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun edit(context: Context, block: SharedPreferences.Editor.() -> Unit) {
        of(context).edit().apply(block).apply()
    }
}