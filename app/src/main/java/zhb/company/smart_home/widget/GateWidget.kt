package zhb.company.smart_home.widget

import android.app.KeyguardManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named
import zhb.company.smart_home.R
import zhb.company.smart_home.data.gate.GateControl
import zhb.company.smart_home.data.gate.tmt.TmtGates
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.data.repository.AuthRepository
import zhb.company.smart_home.di.APP_SCOPE
import zhb.company.smart_home.domain.gate.GateAction
import zhb.company.smart_home.domain.gate.GateArming
import zhb.company.smart_home.domain.gate.GateCommand

/**
 * The gate widgets on the home screen, for a signed-in user only. A gate button needs two taps ([GateArming]): the first
 * arms it (amber disc, the caption asks for the second tap), a second tap within a few seconds
 * sends the command once through [GateControl] (the bridge at home, the TMT cloud away). The
 * widgets are plain RemoteViews, redrawn only to show and clear an armed button.
 */
object GateWidgets {
    const val WINDOW_MS = 4_000L
    val arming = GateArming(WINDOW_MS)

    /** 4x1 widget: these gates' open and close, left and right of the voice button. */
    const val LEFT_GATE = "dvoriste"
    const val RIGHT_GATE = "plac"

    fun armed(): GateAction? = arming.armed(SystemClock.elapsedRealtime())

    fun tapIntent(context: Context, requestCode: Int, action: GateAction): PendingIntent = PendingIntent.getBroadcast(
        context,
        requestCode,
        Intent(context, GateWidgetClickReceiver::class.java)
            .putExtra(GateWidgetClickReceiver.EXTRA_GATE, action.gateId)
            .putExtra(GateWidgetClickReceiver.EXTRA_COMMAND, action.command.id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Redraws every gate widget with the current armed button. */
    fun redraw(context: Context, gates: TmtGates) {
        val manager = AppWidgetManager.getInstance(context)
        val armed = armed()
        manager.getAppWidgetIds(ComponentName(context, GateWidgetProvider::class.java)).takeIf { it.isNotEmpty() }
            ?.let { manager.updateAppWidget(it, GateWidgetProvider.views(context, gates, armed)) }
        manager.getAppWidgetIds(ComponentName(context, GatesWidgetProvider::class.java)).takeIf { it.isNotEmpty() }
            ?.let { manager.updateAppWidget(it, GatesWidgetProvider.views(context, gates, armed)) }
    }

    fun name(context: Context, gates: TmtGates, id: String): String = gates.get(id)?.name ?: when (id) {
        LEFT_GATE -> context.getString(R.string.gates_widget_left)
        RIGHT_GATE -> context.getString(R.string.gates_widget_right)
        else -> id
    }
}

/**
 * 2x1: one disc per gate built into the app ([TmtGates]) that opens it, with two taps.
 * The tap goes to [GateWidgetClickReceiver], which is not exported.
 */
class GateWidgetProvider : AppWidgetProvider(), KoinComponent {
    private val gates: TmtGates by inject()

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, views(context, gates, GateWidgets.armed()))
    }

    companion object {
        private val SLOTS = listOf(
            Triple(R.id.gate_slot_1, R.id.gate_button_1, R.id.gate_label_1),
            Triple(R.id.gate_slot_2, R.id.gate_button_2, R.id.gate_label_2),
            Triple(R.id.gate_slot_3, R.id.gate_button_3, R.id.gate_label_3),
        )

        fun views(context: Context, gates: TmtGates, armed: GateAction?): RemoteViews = RemoteViews(context.packageName, R.layout.widget_gate).apply {
            val linked = gates.all
            setViewVisibility(R.id.gate_hint, if (linked.isEmpty()) View.VISIBLE else View.GONE)
            SLOTS.forEachIndexed { i, (slot, button, label) ->
                val gate = linked.getOrNull(i)
                // Without gates the first disc stays as a picture next to the hint.
                setViewVisibility(slot, if (gate != null || i == 0) View.VISIBLE else View.GONE)
                if (gate == null) return@forEachIndexed
                val action = GateAction(gate.id, GateCommand.OPEN)
                val isArmed = action == armed
                setTextViewText(label, if (isArmed) context.getString(R.string.gate_widget_confirm) else gate.name)
                setInt(button, "setBackgroundResource", if (isArmed) R.drawable.widget_gate_armed_background else R.drawable.widget_door_background)
                setOnClickPendingIntent(button, GateWidgets.tapIntent(context, i, action))
                setContentDescription(button, context.getString(R.string.gate_widget_open, gate.name))
            }
        }
    }
}

/** 4x1: open and close for two gates, the voice command between them. */
class GatesWidgetProvider : AppWidgetProvider(), KoinComponent {
    private val gates: TmtGates by inject()

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, views(context, gates, GateWidgets.armed()))
    }

    companion object {
        fun views(context: Context, gates: TmtGates, armed: GateAction?): RemoteViews = RemoteViews(context.packageName, R.layout.widget_gates).apply {
            side(context, gates, armed, GateWidgets.LEFT_GATE, R.id.gates_left_caption, R.id.gates_left_open, R.id.gates_left_close, 10)
            side(context, gates, armed, GateWidgets.RIGHT_GATE, R.id.gates_right_caption, R.id.gates_right_open, R.id.gates_right_close, 20)
            val voice = PendingIntent.getActivity(
                context,
                30,
                RadioVoiceActivity.intent(context),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            setOnClickPendingIntent(R.id.gates_voice, voice)
        }

        private fun RemoteViews.side(
            context: Context, gates: TmtGates, armed: GateAction?, gateId: String,
            caption: Int, open: Int, close: Int, requestCode: Int,
        ) {
            val name = GateWidgets.name(context, gates, gateId)
            setTextViewText(caption, name)
            val halves = listOf(
                Half(open, GateAction(gateId, GateCommand.OPEN), R.string.gate_do_open, R.string.gate_widget_open,
                    R.drawable.widget_gates_seg_open, R.drawable.widget_gates_seg_open_armed, R.color.gates_widget_on_open),
                Half(close, GateAction(gateId, GateCommand.CLOSE), R.string.gate_do_close, R.string.gate_widget_close,
                    R.drawable.widget_gates_seg_close, R.drawable.widget_gates_seg_close_armed, R.color.gates_widget_on_pill),
            )
            for (h in halves) {
                val isArmed = h.action == armed
                val ink = if (isArmed) R.color.gates_widget_on_armed else h.ink
                setInt(h.root, "setBackgroundResource", if (isArmed) h.armedBackground else h.background)
                setTextViewText(h.text, context.getString(if (isArmed) R.string.gate_widget_confirm else h.label))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    // Resolved by the launcher when it draws, so light and dark (and wallpaper) colors follow the phone.
                    setColorStateList(h.text, "setTextColor", ink)
                    setColorStateList(h.icon, "setImageTintList", ink)
                } else {
                    setTextColor(h.text, context.getColor(ink))
                    setInt(h.icon, "setColorFilter", context.getColor(ink))
                }
                setOnClickPendingIntent(h.root, GateWidgets.tapIntent(context, requestCode + h.action.command.ordinal, h.action))
                setContentDescription(h.root, context.getString(h.description, name))
            }
        }

        /** One half of a gate's split button (the layout names its views `<root>_icon` and `<root>_text`). */
        private class Half(
            val root: Int, val action: GateAction, val label: Int, val description: Int,
            val background: Int, val armedBackground: Int, val ink: Int,
        ) {
            val icon = ICONS.getValue(root)
            val text = TEXTS.getValue(root)
        }

        private val ICONS = mapOf(
            R.id.gates_left_open to R.id.gates_left_open_icon, R.id.gates_left_close to R.id.gates_left_close_icon,
            R.id.gates_right_open to R.id.gates_right_open_icon, R.id.gates_right_close to R.id.gates_right_close_icon,
        )

        private val TEXTS = mapOf(
            R.id.gates_left_open to R.id.gates_left_open_text, R.id.gates_left_close to R.id.gates_left_close_text,
            R.id.gates_right_open to R.id.gates_right_open_text, R.id.gates_right_close to R.id.gates_right_close_text,
        )
    }
}

/** First tap arms the button, a second tap on it within [GateWidgets.WINDOW_MS] sends the command once. */
class GateWidgetClickReceiver : BroadcastReceiver(), KoinComponent {
    private val control: GateControl by inject()
    private val gates: TmtGates by inject()
    private val auth: AuthRepository by inject()
    private val scope: CoroutineScope by inject(named(APP_SCOPE))

    override fun onReceive(context: Context, intent: Intent) {
        // Home screen widgets need an unlocked phone; this also covers a lock screen that shows widgets.
        if (context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return
        val id = intent.getStringExtra(EXTRA_GATE) ?: return
        val command = GateCommand.entries.firstOrNull { it.id == intent.getStringExtra(EXTRA_COMMAND) } ?: GateCommand.OPEN
        val action = GateAction(id, command)
        val app = context.applicationContext
        val now = SystemClock.elapsedRealtime()
        val pending = goAsync()
        scope.launch {
            try {
                // Only a signed-in user moves a gate; nothing is armed otherwise.
                if (!auth.hasSavedSession()) {
                    toast(app, app.getString(R.string.gate_widget_signed_out))
                    return@launch
                }
                if (!GateWidgets.arming.tap(action, now)) {
                    // Armed: show it, and clear it again once the window has run out.
                    GateWidgets.redraw(app, gates)
                    scope.launch {
                        delay(GateWidgets.WINDOW_MS + 200)
                        GateWidgets.redraw(app, gates)
                    }
                    return@launch
                }
                GateWidgets.redraw(app, gates)
                val name = GateWidgets.name(app, gates, id)
                // Away from Wi-Fi it goes straight to the cloud (about 3-5 s); on a foreign Wi-Fi it
                // first tries the house (3 s per broker). A background broadcast may take longer than this.
                val outcome = withTimeoutOrNull(BUDGET_MS) { control.send(id, command) } ?: CommandOutcome.Timeout
                val message = when (outcome) {
                    is CommandOutcome.Accepted -> app.getString(
                        if (command == GateCommand.CLOSE) R.string.gate_widget_closing else R.string.gate_widget_opening,
                        name,
                    )
                    is CommandOutcome.Rejected -> app.getString(
                        when {
                            outcome.error == GateControl.SIGNED_OUT -> R.string.gate_widget_signed_out
                            outcome.error.startsWith("gate_offline") || outcome.error.startsWith("cloud_offline") -> R.string.gate_msg_offline
                            outcome.error.startsWith("no_ack") -> R.string.gate_msg_no_ack
                            else -> R.string.gate_msg_rejected
                        },
                    )
                    CommandOutcome.Timeout -> app.getString(R.string.gate_msg_no_ack)
                    CommandOutcome.NotConnected -> app.getString(R.string.gate_widget_no_connection)
                }
                toast(app, message)
            } finally {
                pending.finish()
            }
        }
    }

    private fun toast(app: Context, text: String) {
        android.os.Handler(app.mainLooper).post { Toast.makeText(app, text, Toast.LENGTH_SHORT).show() }
    }

    companion object {
        const val EXTRA_GATE = "gate"
        const val EXTRA_COMMAND = "command"
        private const val BUDGET_MS = 25_000L
    }
}

/** Redraws the gate widgets whenever the signed-in user's gates arrive (sign-in) or go (sign-out). */
class GateWidgetSync(context: Context, gates: TmtGates, scope: CoroutineScope) {
    init {
        val app = context.applicationContext
        scope.launch { gates.gates.collect { GateWidgets.redraw(app, gates) } }
    }
}
