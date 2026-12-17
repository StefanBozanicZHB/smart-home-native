package zhb.company.smart_home.domain.gate

/** A widget button: which gate and what to do. */
data class GateAction(val gateId: String, val command: GateCommand)

/**
 * Two taps for a gate on the home screen, so a gate never moves from a brushed widget: the first
 * tap arms that button, a second tap on the same button within [windowMs] sends the command.
 * Tapping another button arms that one instead; nothing is sent after the window runs out.
 */
class GateArming(private val windowMs: Long = 4_000) {
    private var armed: GateAction? = null
    private var armedAt = 0L

    /** True when this tap confirms [action] (send it now); false when it only armed it. */
    @Synchronized
    fun tap(action: GateAction, now: Long): Boolean {
        if (armed == action && now - armedAt <= windowMs) {
            armed = null
            return true
        }
        armed = action
        armedAt = now
        return false
    }

    /** The armed button, or null once its window has run out. */
    @Synchronized
    fun armed(now: Long): GateAction? = armed?.takeIf { now - armedAt <= windowMs }

    @Synchronized
    fun disarm(action: GateAction) {
        if (armed == action) armed = null
    }
}
