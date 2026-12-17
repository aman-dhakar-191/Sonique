package io.github.amandhakar.sonique.agent

import android.content.Context

/** Settings > AI agents. Everything is off until the user turns it on. */
class AgentPrefs(context: Context) {
    private val p = context.getSharedPreferences("sonique_agents", Context.MODE_PRIVATE)

    /** Agent apps (like Agent Bridge) may use Sonique's tools at all. */
    var enabled: Boolean
        get() = p.getBoolean("enabled", false)
        set(v) = p.edit().putBoolean("enabled", v).apply()
}
