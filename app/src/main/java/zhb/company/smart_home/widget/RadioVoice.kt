package zhb.company.smart_home.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.android.ext.android.inject
import org.koin.core.qualifier.named
import zhb.company.smart_home.R
import zhb.company.smart_home.data.gate.GateControl
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.data.repository.AuthRepository
import zhb.company.smart_home.data.wall.RadioRemote
import zhb.company.smart_home.di.APP_SCOPE
import zhb.company.smart_home.domain.wall.VoiceCommand
import zhb.company.smart_home.domain.wall.VoiceCommands

/**
 * Voice command for the wall tablet's radio, from the phone: opens the system speech prompt
 * (Google's listening window, Serbian), turns the sentence into a radio command and sends it to the
 * tablet ([RadioRemote]); gate commands go straight to the gates' bridge instead. Started by the Quick Settings tile and the home screen widget. The
 * activity itself shows nothing and closes at once; the outcome is a short message.
 */
class RadioVoiceActivity : ComponentActivity() {
    private val remote: RadioRemote by inject()
    private val auth: AuthRepository by inject()
    private val scope: CoroutineScope by inject(named(APP_SCOPE))

    private val listen = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        if (heard.isEmpty()) return@registerForActivityResult finish() // cancelled or nothing said
        val command = VoiceCommands.parse(heard)
        val app = applicationContext
        if (command == null) {
            toast(app, getString(R.string.radio_voice_not_understood, heard.first()))
            return@registerForActivityResult finish()
        }
        scope.launch {
            val outcome = withTimeoutOrNull(BUDGET_MS) { remote.send(command) } ?: CommandOutcome.Timeout
            val gate = command is VoiceCommand.Gate
            val message = when {
                outcome is CommandOutcome.NotConnected && !auth.hasSavedSession() -> app.getString(R.string.door_widget_signed_out)
                // Gates go straight to the TMT bridge, without the tablet.
                gate && outcome is CommandOutcome.Accepted -> app.getString(R.string.gate_voice_done, heard.first())
                gate && outcome is CommandOutcome.Rejected && outcome.error == GateControl.SIGNED_OUT -> app.getString(R.string.door_widget_signed_out)
                gate && outcome is CommandOutcome.Rejected -> app.getString(R.string.gate_msg_rejected)
                gate && outcome is CommandOutcome.Timeout -> app.getString(R.string.gate_msg_no_ack)
                outcome is CommandOutcome.Accepted -> app.getString(R.string.radio_voice_done, heard.first())
                outcome is CommandOutcome.Rejected -> app.getString(R.string.radio_voice_rejected)
                outcome is CommandOutcome.Timeout -> app.getString(R.string.radio_voice_no_answer)
                outcome is CommandOutcome.NotConnected -> app.getString(R.string.heating_msg_not_connected)
                else -> null // the previous command is still on its way
            }
            if (message != null) toast(app, message)
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return // the prompt is already open (recreated)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, LANGUAGE)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, LANGUAGE)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.radio_voice_prompt))
        try {
            listen.launch(intent)
        } catch (_: ActivityNotFoundException) {
            toast(applicationContext, getString(R.string.wall_voice_unavailable))
            finish()
        }
    }

    private fun toast(app: Context, text: String) {
        android.os.Handler(app.mainLooper).post { Toast.makeText(app, text, Toast.LENGTH_SHORT).show() }
    }

    companion object {
        private const val LANGUAGE = "sr-RS"
        /** A gate answers once its controller acknowledged, up to about 12 s. */
        private const val BUDGET_MS = 20_000L

        fun intent(context: Context): Intent =
            Intent(context, RadioVoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}

/** Quick Settings tile: tap, say the radio command. On a locked phone Android asks to unlock first. */
class RadioVoiceTileService : TileService() {
    override fun onClick() {
        if (isLocked) unlockAndRun(::open) else open()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun open() {
        val intent = RadioVoiceActivity.intent(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

/** 1x1 home screen microphone button for the tablet's radio; drawn once, never updated. */
class RadioVoiceWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val tap = PendingIntent.getActivity(
            context,
            0,
            RadioVoiceActivity.intent(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val views = RemoteViews(context.packageName, R.layout.widget_radio_voice).apply {
            setOnClickPendingIntent(R.id.radio_voice_button, tap)
        }
        manager.updateAppWidget(ids, views)
    }
}
