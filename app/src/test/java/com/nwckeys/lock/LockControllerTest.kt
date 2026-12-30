package com.nwckeys.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockControllerTest {
    private var now = 1_000_000L
    private val lock = LockController(nowMs = { now }, idleLimitMs = 60_000)

    @Test fun startsLocked() {
        assertTrue(lock.locked.value)
    }

    @Test fun staysLockedHoweverMuchTimePassesOrIsTouched() {
        lock.touched()
        now += 5_000
        lock.tick()
        assertTrue(lock.locked.value)
    }

    @Test fun unlocksOnlyWhenTold() {
        lock.unlocked()
        assertFalse(lock.locked.value)
    }

    @Test fun locksAfterSixtySecondsWithoutATouch() {
        lock.unlocked()
        now += 59_999
        lock.tick()
        assertFalse(lock.locked.value)
        now += 1
        lock.tick()
        assertTrue(lock.locked.value)
    }

    @Test fun aTouchRestartsTheCountdown() {
        lock.unlocked()
        now += 50_000
        lock.touched()
        now += 50_000
        lock.tick()
        assertFalse(lock.locked.value)
        now += 10_000
        lock.tick()
        assertTrue(lock.locked.value)
    }

    @Test fun locksImmediatelyWhenTold() {
        lock.unlocked()
        lock.lock()
        assertTrue(lock.locked.value)
    }

    @Test fun aTouchWhileLockedDoesNotUnlock() {
        lock.unlocked()
        lock.lock()
        lock.touched()
        lock.tick()
        assertTrue(lock.locked.value)
    }
}

class GracePeriodTest {
    private var now = 1_000_000L
    private var graceMs = 5 * 60_000L
    private var lockedCount = 0
    private val lock = LockController(nowMs = { now }, idleLimitMs = 60_000, graceMs = { graceMs }, onLocked = { lockedCount++ })

    @Test fun noGraceBeforeTheFirstUnlock() {
        assertFalse(lock.withinGrace())
    }

    @Test fun aRevealRightAfterUnlockNeedsNoNewCheck() {
        lock.unlocked()
        now += 4 * 60_000
        assertTrue(lock.withinGrace())
        now += 60_000
        assertFalse(lock.withinGrace())
    }

    @Test fun aConfirmedCheckStartsTheGraceAgain() {
        lock.unlocked()
        now += 6 * 60_000
        lock.touched()
        assertFalse(lock.withinGrace())
        lock.confirmed()
        now += 4 * 60_000
        assertTrue(lock.withinGrace())
    }

    @Test fun offMeansTheOldRules() {
        graceMs = 0
        lock.unlocked()
        assertFalse(lock.withinGrace())
        assertEquals(0L, lock.left())
        assertTrue(lock.locked.value)
    }

    @Test fun leavingInsideTheGraceKeepsItUnlockedUntilTheEnd() {
        lock.unlocked()
        now += 60_000
        assertEquals(4 * 60_000L, lock.left())
        assertFalse(lock.locked.value)
        now += 3 * 60_000
        lock.returned()
        assertFalse(lock.locked.value)
    }

    @Test fun comingBackAfterTheGraceFindsItLocked() {
        lock.unlocked()
        lock.left()
        now += 5 * 60_000
        lock.returned()
        assertTrue(lock.locked.value)
        assertEquals(1, lockedCount)
    }

    @Test fun theTimerLocksItWhileAwayButNotEarly() {
        lock.unlocked()
        lock.left()
        now += 4 * 60_000
        lock.expireIfOverdue()
        assertFalse(lock.locked.value)
        now += 60_000
        lock.expireIfOverdue()
        assertTrue(lock.locked.value)
    }

    @Test fun theTimerDoesNothingOnceTheAppIsBack() {
        lock.unlocked()
        lock.left()
        lock.returned()
        now += 5 * 60_000
        lock.expireIfOverdue()
        assertFalse(lock.locked.value)
    }

    @Test fun leavingAfterTheGraceLocksAtOnce() {
        lock.unlocked()
        now += 5 * 60_000
        lock.touched()
        assertEquals(0L, lock.left())
        assertTrue(lock.locked.value)
    }

    @Test fun anUntouchedAppLocksWhenTheGraceEnds() {
        lock.unlocked()
        now += 5 * 60_000 - 1
        lock.tick()
        assertFalse(lock.locked.value)
        now += 1
        lock.tick()
        assertTrue(lock.locked.value)
    }

    @Test fun anAppInUseWhenTheGraceEndsLocksAMinuteAfterTheLastTouch() {
        lock.unlocked()
        now += 4 * 60_000 + 30_000
        lock.touched()
        now += 30_000
        lock.tick()
        assertFalse(lock.locked.value)
        now += 29_999
        lock.tick()
        assertFalse(lock.locked.value)
        now += 1
        lock.tick()
        assertTrue(lock.locked.value)
    }

    @Test fun lengtheningTheGraceAfterItExpiredDoesNotReopenIt() {
        lock.unlocked()
        now += 6 * 60_000
        lock.touched()
        graceMs = 15 * 60_000
        lock.graceSettingChanged()
        assertFalse(lock.withinGrace())
    }

    @Test fun switchingFromOffToFifteenDoesNotSkipTheNextCheck() {
        graceMs = 0
        lock.unlocked()
        graceMs = 15 * 60_000
        lock.graceSettingChanged()
        assertFalse(lock.withinGrace())
        lock.confirmed()
        assertTrue(lock.withinGrace())
    }

    @Test fun lockingByHandEndsTheGrace() {
        lock.unlocked()
        lock.lock()
        lock.unlocked()
        lock.lock()
        assertFalse(lock.withinGrace())
    }

    @Test fun turningItOffEndsTheGraceAtOnce() {
        lock.unlocked()
        graceMs = 0
        assertFalse(lock.withinGrace())
        assertEquals(0L, lock.left())
        assertTrue(lock.locked.value)
    }

    @Test fun everyLeaveRunsTheListenersEvenInsideTheGrace() {
        var dropped = 0
        val remove = lock.onLeave { dropped++ }
        lock.unlocked()
        lock.left()
        assertEquals(1, dropped)
        remove()
        lock.returned()
        lock.left()
        assertEquals(1, dropped)
    }
}
