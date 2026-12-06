package com.pocketai.app

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.*
import android.speech.*

class WakeWordService : Service() {
    companion object {
        @Volatile var onWakeCommand: ((String) -> Unit)? = null
        @Volatile var isRunning = false
        @Volatile var isPaused = false
        private const val CH_WAKE = "pocketai_wake"
        private const val CH_REPLY = "pocketai_wake_reply"

        fun postReply(ctx: Context, title: String, text: String) {
            runCatching {
                val nm = ctx.getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(NotificationChannel(CH_REPLY, "D-Cyph3r Wake Replies", NotificationManager.IMPORTANCE_HIGH))
                val pi = PendingIntent.getActivity(ctx, 202, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val n = Notification.Builder(ctx, CH_REPLY)
                    .setContentTitle(title)
                    .setContentText(text.take(120))
                    .setStyle(Notification.BigTextStyle().bigText(text.take(900)))
                    .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                    .setContentIntent(pi)
                    .setAutoCancel(true)
                    .build()
                nm.notify(103, n)
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var wakeWord = "ultron"
    private var langTag = "mix"

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        wakeWord = intent?.getStringExtra("wakeWord")?.trim()?.lowercase()?.ifBlank { "ultron" } ?: wakeWord
        langTag = intent?.getStringExtra("langTag") ?: langTag
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_WAKE, "D-Cyph3r Wake Listener", NotificationManager.IMPORTANCE_LOW))
        val notif = Notification.Builder(this, CH_WAKE)
            .setContentTitle("D-Cyph3r Wake Mode")
            .setContentText("Listening for \"$wakeWord\"...")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(102, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(102, notif)
        isRunning = true; isPaused = false
        handler.post { startLoop() }
        return START_STICKY
    }

    private fun startLoop() {
        if (!isRunning || isPaused || !SpeechRecognizer.isRecognitionAvailable(this)) {
            if (isRunning) handler.postDelayed({ startLoop() }, 1200L)
            return
        }
        runCatching {
            rec?.destroy()
            rec = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(p: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(r: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(p: Bundle?) {}
                    override fun onEvent(t: Int, p: Bundle?) {}
                    override fun onError(e: Int) { if (isRunning) handler.postDelayed({ startLoop() }, 1250L) }
                    override fun onResults(res: Bundle?) {
                        val txt = res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                        val lw = txt.lowercase()
                        val aliases = if (wakeWord == "ultron") listOf("ultron", "altron", "ultran", "altran") else listOf(wakeWord)
                        val hit = aliases.firstOrNull { lw.contains(it) }
                        if (hit != null) {
                            val cmd = txt.replaceFirst(Regex("""(?i)^.*?\b(?:hey\s+|ok\s+)?${Regex.escape(hit)}[,:\s]*"""), "").trim()
                            if (cmd.isNotEmpty()) {
                                val cb = onWakeCommand
                                if (cb != null) cb(cmd)
                                else startActivity(Intent(this@WakeWordService, MainActivity::class.java).putExtra("wake_cmd", cmd).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                            } else {
                                postReply(this@WakeWordService, "Ultron", "I'm listening — speak your command.")
                            }
                        }
                        if (isRunning) handler.postDelayed({ startLoop() }, 850L)
                    }
                })
            }
            val lang = if (langTag == "mix") "en-IN" else langTag
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
                if (langTag == "mix") putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf("hi-IN", "pa-IN", "en-US"))
            }
            rec?.startListening(i)
        }.onFailure { if (isRunning) handler.postDelayed({ startLoop() }, 1500L) }
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        runCatching { rec?.destroy() }; rec = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
