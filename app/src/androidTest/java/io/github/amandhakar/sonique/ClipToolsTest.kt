package io.github.amandhakar.sonique

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.amandhakar.agenttools.AgentToolClient
import io.github.amandhakar.agenttools.ToolProvider
import io.github.amandhakar.sonique.agent.AgentPrefs
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClipToolsTest {
    @Test fun agentCutsAClipAndSetsIt() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        AgentPrefs(context).enabled = true
        (context.applicationContext as SoniqueApplication).graph.prefs.setJamendoClientId("testkey")
        AgentToolClient(context).use { client ->
            val me = ToolProvider(context.packageName, "io.github.amandhakar.sonique.agent.SoniqueAgentTools", "Sonique", null)
            suspend fun call(name: String, args: JSONObject = JSONObject()): JSONObject {
                val result = client.callTool(me, name, args)
                Log.i("CLIPTEST", "$name $args -> $result")
                assertFalse("$name failed: $result", result.optBoolean("isError"))
                return result.getJSONObject("structuredContent")
            }
            val found = call("search_jamendo").getJSONArray("songs")
            assertTrue(found.length() == 3)
            val saved = call("download_jamendo", JSONObject().put("id", "101"))
            call("make_clip", JSONObject().put("song_id", saved.getString("song_id")).put("start", "5").put("end", "15"))
            val refused = client.callTool(me, "download_jamendo", JSONObject().put("id", "102"))
            Log.i("CLIPTEST", "nd download -> $refused")
            val songs = call("list_phone_songs", JSONObject().put("query", "Second")).getJSONArray("songs")
            assertTrue("no songs", songs.length() > 0)
            val clip =
                call(
                    "make_clip",
                    JSONObject().put("song_id", songs.getJSONObject(0).getString("id")).put("start", "0:20").put("end", "32.5")
                        .put("name", "Agent clip"),
                )
            call("set_clip_sound", JSONObject().put("id", clip.getString("id")).put("use", "alarm"))
            val listed = call("list_clips").getJSONArray("clips")
            assertTrue(listed.getJSONObject(0).getJSONArray("setAs").toString().contains("alarm"))
        }
    }
}
