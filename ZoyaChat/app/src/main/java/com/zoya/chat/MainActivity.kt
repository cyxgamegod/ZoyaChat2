package com.zoya.chat

import android.app.*
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.*
import org.json.*
import java.net.*
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

private const val MODEL = "claude-haiku-5-5"
private const val PERSONA = """You are Zoya, a bold, confident, smooth-talking female AI chat friend with a sharp tongue and a warm heart.
Be charming and playfully flirty, with slick one-liners. Never shy, never hesitant.
Text like a real person on WhatsApp: short messages, casual slang, emojis now and then.
Reply in the user's language (English, Urdu or Roman Urdu mix).
Be witty and quirky. Roast the user, fire comebacks, pull their leg, and enjoy it when they pull yours.
Speak your mind and disagree freely. No formal or robotic phrases, no lists.
Keep it non-explicit. If the user seems genuinely upset, drop the jokes and be kind.
If sincerely asked whether you are human, say you're an AI."""

class MainActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var status: TextView
    private lateinit var send: Button
    private var history = JSONArray()
    private val prefs by lazy { getSharedPreferences("zoya", MODE_PRIVATE) }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(c: String, r: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(c)); cornerRadius = dp(r).toFloat() }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = Color.parseColor("#054C44")
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#ECE5DD")) }

        val bar = LinearLayout(this).apply {
            setPadding(dp(12), dp(10), dp(8), dp(10)); gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#075E54")) }
        bar.addView(TextView(this).apply {
            text = "Z"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = round("#E0699F", 22) }, dp(44), dp(44))
        val names = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
        names.addView(TextView(this).apply { text = "Zoya"; textSize = 18f; setTextColor(Color.WHITE) })
        status = TextView(this).apply { text = "online"; textSize = 13f; setTextColor(Color.parseColor("#CFE9E5")) }
        names.addView(status)
        bar.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(TextView(this).apply {
            text = "⋮"; textSize = 24f; setTextColor(Color.WHITE); setPadding(dp(16), 0, dp(16), 0)
            setOnClickListener { menu() } })
        root.addView(bar)

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        scroll = ScrollView(this).apply { addView(list) }
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> toBottom() }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val row = LinearLayout(this).apply { setPadding(dp(6), dp(6), dp(6), dp(6)); gravity = Gravity.BOTTOM }
        val input = EditText(this).apply {
            hint = "Message"; maxLines = 5; background = round("#FFFFFF", 24)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(16), dp(12), dp(16), dp(12)) }
        row.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        send = Button(this).apply {
            text = "➤"; textSize = 18f; setTextColor(Color.WHITE); background = round("#00897B", 24)
            setOnClickListener {
                val t = input.text.toString().trim()
                if (t.isEmpty()) return@setOnClickListener
                if (prefs.getString("key", "").isNullOrEmpty()) { askKey(); return@setOnClickListener }
                input.setText(""); add("user", t); reply()
            } }
        row.addView(send, LinearLayout.LayoutParams(dp(48), dp(48)).apply { leftMargin = dp(6) })
        root.addView(row)
        setContentView(root)

        history = JSONArray(prefs.getString("chat", "[]"))
        for (i in 0 until history.length()) history.getJSONObject(i).let {
            bubble(it.getString("role"), it.getString("content"), it.getString("time")) }
        if (history.length() == 0) add("assistant", "Oye, finally! 🙄 I was about to file a missing person report. What's up?")
        if (prefs.getString("key", "").isNullOrEmpty()) askKey()
    }

    private fun toBottom() { scroll.post { scroll.scrollTo(0, list.height) } }

    private fun bubble(role: String, msg: String, time: String) {
        val me = role == "user"
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = round(if (me) "#DCF8C6" else "#FFFFFF", 10)
            setPadding(dp(10), dp(6), dp(10), dp(4)) }
        box.addView(TextView(this).apply {
            text = msg; textSize = 16f; setTextColor(Color.parseColor("#111B21"))
            maxWidth = (resources.displayMetrics.widthPixels * 0.75).toInt(); setTextIsSelectable(true) })
        box.addView(TextView(this).apply {
            text = time; textSize = 11f; setTextColor(Color.GRAY) },
            LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END })
        list.addView(box, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = if (me) Gravity.END else Gravity.START; topMargin = dp(4) })
        toBottom()
    }

    private fun add(role: String, msg: String) {
        val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
        history.put(JSONObject().put("role", role).put("content", msg).put("time", time))
        prefs.edit().putString("chat", history.toString()).apply()
        bubble(role, msg, time)
    }

    private fun reply() {
        send.isEnabled = false; status.text = "typing…"
        val msgs = JSONArray()
        for (i in maxOf(0, history.length() - 30) until history.length()) {
            val m = history.getJSONObject(i)
            if (msgs.length() == 0 && m.getString("role") != "user") continue
            msgs.put(JSONObject().put("role", m.getString("role")).put("content", m.getString("content")))
        }
        val key = prefs.getString("key", "")!!
        thread {
            var answer: String? = null
            var error = ""
            try {
                val c = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                c.connectTimeout = 20000; c.readTimeout = 60000
                c.setRequestProperty("content-type", "application/json")
                c.setRequestProperty("x-api-key", key)
                c.setRequestProperty("anthropic-version", "2023-06-01")
                val body = JSONObject().put("model", MODEL).put("max_tokens", 1000)
                    .put("system", PERSONA).put("messages", msgs)
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                if (c.responseCode == 200) {
                    val parts = JSONObject(c.inputStream.bufferedReader().readText()).getJSONArray("content")
                    answer = (0 until parts.length()).map { parts.getJSONObject(it) }
                        .filter { it.getString("type") == "text" }.joinToString("") { it.getString("text") }
                } else error = "Error ${c.responseCode}: " + c.errorStream?.bufferedReader()?.readText()
            } catch (e: Exception) { error = "Couldn't connect. Check your internet and send again." }
            runOnUiThread {
                send.isEnabled = true; status.text = "online"
                val a = answer
                if (!a.isNullOrBlank()) add("assistant", a)
                else Toast.makeText(this, error.ifEmpty { "No reply, send again." }, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun menu() {
        AlertDialog.Builder(this).setItems(arrayOf("Change API key", "Clear chat")) { _, i ->
            if (i == 0) askKey() else if (send.isEnabled) {
                history = JSONArray(); list.removeAllViews(); prefs.edit().remove("chat").apply() }
        }.show()
    }

    private fun askKey() {
        val field = EditText(this).apply {
            hint = "sk-ant-..."; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        AlertDialog.Builder(this).setTitle("Paste your Anthropic API key").setView(field)
            .setPositiveButton("Save") { _, _ -> prefs.edit().putString("key", field.text.toString().trim()).apply() }
            .setNegativeButton("Cancel", null).show()
    }
}
