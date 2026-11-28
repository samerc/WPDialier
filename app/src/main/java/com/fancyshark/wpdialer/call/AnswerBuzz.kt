package com.fancyshark.wpdialer.call

import android.telecom.Call

/**
 * "Vibrate when my call is answered": decides from a call's state history
 * whether the transition to ACTIVE is the far end picking up an outgoing
 * call. Unhold, swap, merge and answering an incoming call all reach ACTIVE
 * too and must stay silent. Pure, so it is unit-tested.
 */
object AnswerBuzz {
    fun shouldBuzz(previous: Int?, now: Int, outgoing: Boolean, alreadyBuzzed: Boolean): Boolean =
        outgoing && !alreadyBuzzed && now == Call.STATE_ACTIVE &&
            (previous == Call.STATE_DIALING || previous == Call.STATE_CONNECTING)
}
