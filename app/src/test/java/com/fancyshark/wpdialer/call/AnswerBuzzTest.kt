package com.fancyshark.wpdialer.call

import android.telecom.Call
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerBuzzTest {

    @Test fun buzzesWhenAnOutgoingCallIsAnswered() {
        assertTrue(AnswerBuzz.shouldBuzz(Call.STATE_DIALING, Call.STATE_ACTIVE, true, false))
        assertTrue(AnswerBuzz.shouldBuzz(Call.STATE_CONNECTING, Call.STATE_ACTIVE, true, false))
    }

    @Test fun staysSilentForEverythingElse() {
        // Answering an incoming call.
        assertFalse(AnswerBuzz.shouldBuzz(Call.STATE_RINGING, Call.STATE_ACTIVE, false, false))
        // Unhold / swap / merge on an outgoing call.
        assertFalse(AnswerBuzz.shouldBuzz(Call.STATE_HOLDING, Call.STATE_ACTIVE, true, false))
        // Not an answer at all.
        assertFalse(AnswerBuzz.shouldBuzz(Call.STATE_DIALING, Call.STATE_HOLDING, true, false))
        assertFalse(AnswerBuzz.shouldBuzz(null, Call.STATE_ACTIVE, true, false))
        // Only once per call.
        assertFalse(AnswerBuzz.shouldBuzz(Call.STATE_DIALING, Call.STATE_ACTIVE, true, true))
    }
}
