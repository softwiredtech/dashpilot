package com.softwiredtech.dashpilot.datasource

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LateGattCallbacksTest {
    private val late = LateGattCallbacks<String>()

    @Test
    fun lateReplyIsSwallowedOnceThenNextOpCompletes() {
        late.sent()                                     // A
        late.gaveUp("w:ctrl")
        late.sent()                                     // B, same key
        assertTrue(late.isLate("w:ctrl", "w:ctrl"))     // A's late reply
        assertFalse(late.isLate("w:ctrl", "w:ctrl"))    // B's own reply completes B
    }

    @Test
    fun lateReplyWithNothingInFlightIsUsedUp() {
        late.sent()
        late.gaveUp("w:ctrl")
        assertTrue(late.isLate("w:ctrl", null))
        late.sent()
        assertFalse(late.isLate("w:ctrl", "w:ctrl"))
    }

    @Test
    fun otherKeysAreNotSwallowed() {
        late.sent()
        late.gaveUp("w:ctrl")
        late.sent()
        assertFalse(late.isLate("r:ctrl", "r:ctrl"))
        assertFalse(late.isLate("w:filter", "w:filter"))
    }

    @Test
    fun lostReplyCostsOneOpNotEveryLaterOne() {
        late.sent()                                     // A: reply lost for good
        late.gaveUp("w:ctrl")
        late.sent()                                     // B
        assertTrue(late.isLate("w:ctrl", "w:ctrl"))     // B's own reply, taken for A's
        late.gaveUp("w:ctrl")                           // B times out: no new expectation
        late.sent()                                     // C
        assertFalse(late.isLate("w:ctrl", "w:ctrl"))    // C completes
    }

    @Test
    fun twoGiveUpsInARowSwallowTwoReplies() {
        late.sent()
        late.gaveUp("w:ctrl")
        late.sent()
        late.gaveUp("w:filter")
        late.sent()
        assertTrue(late.isLate("w:ctrl", "w:ctrl"))
        assertTrue(late.isLate("w:filter", "w:ctrl"))
        assertFalse(late.isLate("w:ctrl", "w:ctrl"))
    }

    @Test
    fun aCompletedOpEndsTheWaitForOlderReplies() {
        late.sent()                                     // A on ctrl: reply lost
        late.gaveUp("w:ctrl")
        late.sent()                                     // B on filter
        assertFalse(late.isLate("w:filter", "w:filter"))
        late.completed()                                // B's reply came after A's would have
        late.sent()                                     // C on ctrl, much later
        assertFalse(late.isLate("w:ctrl", "w:ctrl"))
    }

    @Test
    fun clearForgetsEverything() {
        late.sent()
        late.gaveUp("w:ctrl")
        late.clear()
        assertFalse(late.isLate("w:ctrl", null))
    }
}
