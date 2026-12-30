package com.nwckeys.lock

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Decides whether the app is locked. It starts locked and [onLocked] runs on every lock,
 * which is where the vault key gets forgotten. [nowMs] must be a clock the user cannot
 * change (time since boot).
 *
 * The grace period (decision 19): for [graceMs] after the last successful PIN or
 * fingerprint, a reveal or copy needs no new check, and leaving the app and coming back
 * does not lock it. When the grace period is over, or set to 0 ("off"), the 1.0 rules
 * apply: leaving locks at once, and the app locks after [idleLimitMs] without a touch.
 * Whatever is on screen is dropped the moment the app leaves the screen ([onLeave]); only
 * the vault key is kept, in memory, until the grace period ends.
 */
class LockController(
    private val nowMs: () -> Long,
    private val idleLimitMs: Long = IDLE_LIMIT_MS,
    private val graceMs: () -> Long = { 0L },
    private val onLocked: () -> Unit = {},
) {
    private val _locked = MutableStateFlow(true)
    val locked: StateFlow<Boolean> = _locked

    @Volatile
    private var lastTouchMs = 0L

    /** Time of the last successful PIN or fingerprint, or null when there is none to count from. */
    @Volatile
    private var lastCheckMs: Long? = null

    /** True while a system window the app opened on purpose (the camera permission) is on top. */
    @Volatile
    var systemDialogUp = false

    private val leaveListeners = mutableSetOf<() -> Unit>()

    /** The lock screen or set-up just succeeded. */
    fun unlocked() {
        val now = nowMs()
        lastTouchMs = now
        lastCheckMs = now
        _locked.value = false
    }

    /** A fresh check before a reveal or copy just succeeded; the grace period starts again. */
    fun confirmed() {
        if (!_locked.value) lastCheckMs = nowMs()
    }

    /**
     * The grace setting changed. The period does not carry over: the next reveal, copy or
     * QR code needs a fresh check, whatever the new setting, so lengthening it never
     * turns an expired or switched-off grace period back on.
     */
    fun graceSettingChanged() {
        lastCheckMs = null
    }

    fun lock() {
        lastCheckMs = null
        away = false
        _locked.value = true
        onLocked()
    }

    fun touched() {
        lastTouchMs = nowMs()
    }

    /** True while unlocked and inside the grace period, so a reveal or copy needs no new check. */
    fun withinGrace(): Boolean {
        val grace = graceMs()
        val since = lastCheckMs ?: return false
        return !_locked.value && grace > 0 && nowMs() - since < grace
    }

    /** Milliseconds of grace left, or 0. */
    fun graceLeftMs(): Long {
        if (!withinGrace()) return 0
        return (graceMs() - (nowMs() - (lastCheckMs ?: return 0))).coerceAtLeast(0)
    }

    /**
     * The app left the screen. Screens drop whatever they were showing. Inside the grace
     * period the app stays unlocked and the return value is how long until it must lock
     * (the caller schedules that); otherwise it locks now and returns 0.
     */
    fun left(): Long {
        for (listener in leaveListeners.toList()) listener()
        if (_locked.value) return 0
        val left = graceLeftMs()
        if (left == 0L) lock() else away = true
        return left
    }

    /** The app came back: lock if the grace period ran out while it was away. */
    fun returned() {
        expireIfOverdue()
        away = false
    }

    /** The timer [left] asked for: lock if the app is still away and the grace period is over. */
    fun expireIfOverdue() {
        if (away && !_locked.value && !withinGrace()) lock()
    }

    /** True between [left] (inside the grace period) and [returned]. */
    @Volatile
    private var away = false

    /** Registers [listener] to run each time the app leaves the screen; call the result to remove it. */
    fun onLeave(listener: () -> Unit): () -> Unit {
        leaveListeners += listener
        return { leaveListeners -= listener }
    }

    /**
     * Called about once a second while the app is on screen. Inside the grace period the
     * idle limit does not apply. Outside it the app locks after [idleLimitMs] without a
     * touch: at the end of the period if it has sat untouched, otherwise a minute after the
     * last touch, so nobody is cut off mid-task.
     */
    fun tick() {
        if (_locked.value || withinGrace()) return
        if (nowMs() - lastTouchMs >= idleLimitMs) lock()
    }

    companion object {
        const val IDLE_LIMIT_MS = 60_000L
    }
}
