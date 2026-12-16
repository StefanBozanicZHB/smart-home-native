package zhb.company.smart_home.widget

import android.app.KeyguardManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named
import zhb.company.smart_home.R
import zhb.company.smart_home.data.gate.GateControl
import zhb.company.smart_home.data.gate.tmt.TmtGate
import zhb.company.smart_home.data.gate.tmt.TmtGates
import zhb.company.smart_home.data.node.CommandOutcome
import zhb.company.smart_home.di.APP_SCOPE
import zhb.company.smart_home.domain.gate.GateCommand

/**
 * Home screen buttons for the yard gates: one disc per gate built into the app ([TmtGates]), a tap
 * opens it. Works at home through the bridge and away straight through the TMT cloud
 * ([GateControl]). Plain RemoteViews, drawn once when added; the tap goes to
 * [GateWidgetClickReceiver], which is not exported.
 */
class GateWidgetProvider : AppWidgetProvider(), KoinComponent {
    private val gates: TmtGates by inject()

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, views(context, gates.all))
    }

    companion object {
        private val SLOTS = listOf(
            Triple(R.id.gate_slot_1, R.id.gate_button_1, R.id.gate_label_1),
            Triple(R.id.gate_slot_2, R.id.gate_button_2, R.id.gate_label_2),
            Triple(R.id.gate_slot_3, R.id.gate_button_3, R.id.gate_label_3),
        )

        fun views(context: Context, linked: List<TmtGate>): RemoteViews = RemoteViews(context.packageName, R.layout.widget_gate).apply {
            setViewVisibility(R.id.gate_hint, if (linked.isEmpty()) View.VISIBLE else View.GONE)
            SLOTS.forEachIndexed { i, (slot, button, label) ->
                val gate = linked.getOrNull(i)
                // Without linked gates the first disc stays as a picture next to the hint.
                setViewVisibility(slot, if (gate != null || i == 0) View.VISIBLE else View.GONE)
                if (gate == null) return@forEachIndexed
                setTextViewText(label, gate.name)
                val tap = PendingIntent.getBroadcast(
                    context,
                    i,
                    Intent(context, GateWidgetClickReceiver::class.java).putExtra(GateWidgetClickReceiver.EXTRA_GATE, gate.id),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                setOnClickPendingIntent(button, tap)
                setContentDescription(button, context.getString(R.string.gate_widget_open, gate.name))
            }
        }
    }
}

/** Sends "open" once per tap and shows the answer as a short message. */
class GateWidgetClickReceiver : BroadcastReceiver(), KoinComponent {
    private val control: GateControl by inject()
    private val gates: TmtGates by inject()
    private val scope: CoroutineScope by inject(named(APP_SCOPE))

    override fun onReceive(context: Context, intent: Intent) {
        // Home screen widgets need an unlocked phone; this also covers a lock screen that shows widgets.
        if (context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return
        val id = intent.getStringExtra(EXTRA_GATE) ?: return
        val app = context.applicationContext
        val pending = goAsync()
        scope.launch {
            try {
                val name = gates.get(id)?.name ?: id
                // Away from Wi-Fi it goes straight to the cloud (about 3-5 s); on a foreign Wi-Fi it
                // first tries the house (3 s per broker). A background broadcast may take longer than this.
                val outcome = withTimeoutOrNull(BUDGET_MS) { control.send(id, GateCommand.OPEN) } ?: CommandOutcome.Timeout
                val message = when (outcome) {
                    is CommandOutcome.Accepted -> app.getString(R.string.gate_widget_opening, name)
                    is CommandOutcome.Rejected -> app.getString(
                        when {
                            outcome.error.startsWith("gate_offline") || outcome.error.startsWith("cloud_offline") -> R.string.gate_msg_offline
                            outcome.error.startsWith("no_ack") -> R.string.gate_msg_no_ack
                            else -> R.string.gate_msg_rejected
                        },
                    )
                    CommandOutcome.Timeout -> app.getString(R.string.gate_msg_no_ack)
                    CommandOutcome.NotConnected -> app.getString(R.string.gate_widget_no_connection)
                }
                android.os.Handler(app.mainLooper).post { Toast.makeText(app, message, Toast.LENGTH_SHORT).show() }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_GATE = "gate"
        private const val BUDGET_MS = 25_000L
    }
}
