package com.cuscus.wifiaudiostreaming

import com.cuscus.wifiaudiostreaming.scripting.ScriptActionType
import com.cuscus.wifiaudiostreaming.scripting.ScriptCommand
import com.cuscus.wifiaudiostreaming.scripting.ScriptParams
import com.cuscus.wifiaudiostreaming.scripting.ScriptPolicy
import com.cuscus.wifiaudiostreaming.scripting.ScriptPolicy.Generation
import com.cuscus.wifiaudiostreaming.scripting.ScriptPolicy.Result
import com.cuscus.wifiaudiostreaming.scripting.V3Target
import com.cuscus.wifiaudiostreaming.wfas3.W3
import com.cuscus.wifiaudiostreaming.wfas3.Wfas3PairInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptPolicyTest {

    private fun cmd(action: ScriptActionType, vararg p: Pair<String, String>) =
        ScriptCommand(action, mapOf(*p))

    // -- WFAS v3: strict ------------------------------------------------------

    @Test
    fun v3ServerWithV3OptionsIsAllowed() {
        val c = cmd(
            ScriptActionType.START_SERVER,
            ScriptParams.CODEC to "opus", ScriptParams.OPUSKBPS to "192",
            ScriptParams.LATENCY to "40", ScriptParams.SYNC to "true", ScriptParams.HTTP to "on"
        )
        assertEquals(Result.Allowed, ScriptPolicy.check(c, Generation.V3))
    }

    /** A v2 key or port in a v3 command: refused as a whole, naming the options. */
    @Test
    fun v3RefusesV2Options() {
        val c = cmd(ScriptActionType.CONNECT, ScriptParams.PORT to "9090", ScriptParams.AUTHKEY to "secret")
        val r = ScriptPolicy.check(c, Generation.V3)
        assertEquals(Result.NeedsV2(listOf(ScriptParams.AUTHKEY, ScriptParams.PORT)), r)
    }

    /** Never the value of a refused option, only its name. */
    @Test
    fun refusalsNameOptionsNotValues() {
        val r = ScriptPolicy.check(cmd(ScriptActionType.SET, ScriptParams.AUTHKEY to "hunter2"), Generation.V3)
        assertTrue(r is Result.NeedsV2)
        assertTrue((r as Result.NeedsV2).keys.none { it.contains("hunter2") })
    }

    @Test
    fun v3RefusesOptionsTheActionDoesNotTake() {
        // A server option on a connect command.
        val r = ScriptPolicy.check(cmd(ScriptActionType.CONNECT, ScriptParams.CODEC to "pcm"), Generation.V3)
        assertEquals(Result.Unknown(listOf(ScriptParams.CODEC)), r)
        // Stop takes nothing.
        val s = ScriptPolicy.check(cmd(ScriptActionType.STOP, ScriptParams.MIC to "true"), Generation.V3)
        assertEquals(Result.Unknown(listOf(ScriptParams.MIC)), s)
    }

    @Test
    fun v3RefusesValuesOutOfRange() {
        val r = ScriptPolicy.check(
            cmd(ScriptActionType.START_SERVER, ScriptParams.LATENCY to "5", ScriptParams.CODEC to "mp3"),
            Generation.V3
        )
        assertEquals(Result.BadValues(listOf(ScriptParams.CODEC, ScriptParams.LATENCY)), r)
    }

    /** Unknown keys, typos included, refuse a v3 command. */
    @Test
    fun v3RefusesUnknownKeys() {
        val c = ScriptCommand.build(ScriptActionType.STOP, listOf("stpo" to "1"), null)
        assertEquals(Result.Unknown(listOf("stpo")), ScriptPolicy.check(c, Generation.V3))
    }

    /** What could change who may pair, or the protocol, is not a parameter at all. */
    @Test
    fun v3HasNoParameterForPairingOrProtocol() {
        val all = ScriptActionType.entries.flatMap { ScriptPolicy.allowedV3(it) }.toSet()
        listOf("acceptnew", "pairask", "protocol", "wfasprotocol", "pin", "code", "key")
            .forEach { assertTrue(it !in all) }
        ScriptPolicy.V2_ONLY.forEach { assertTrue(it !in all) }
    }

    // -- WFAS v2: legacy ------------------------------------------------------

    @Test
    fun v2KeepsLegacyBehaviour() {
        val c = cmd(
            ScriptActionType.CONNECT,
            ScriptParams.IP to "192.168.1.5", ScriptParams.PORT to "9090", ScriptParams.AUTHKEY to "k"
        )
        assertEquals(Result.Allowed, ScriptPolicy.check(c, Generation.V2))
        // Out of range still reads as absent with v2, as before.
        assertEquals(Result.Allowed, ScriptPolicy.check(cmd(ScriptActionType.SET, ScriptParams.BUFFER to "1"), Generation.V2))
        // Unknown keys are still ignored with v2.
        val typo = ScriptCommand.build(ScriptActionType.STOP, listOf("stpo" to "1"), null)
        assertEquals(Result.Allowed, ScriptPolicy.check(typo, Generation.V2))
    }

    @Test
    fun v2RefusesV3Options() {
        val r = ScriptPolicy.check(cmd(ScriptActionType.CONNECT, ScriptParams.PAIR to "last"), Generation.V2)
        assertEquals(Result.NeedsV3(listOf(ScriptParams.PAIR)), r)
    }

    @Test
    fun writtenForTellsTheGeneration() {
        assertEquals(Generation.V3, ScriptPolicy.writtenFor(mapOf(ScriptParams.PAIR to "last")))
        assertEquals(Generation.V2, ScriptPolicy.writtenFor(mapOf(ScriptParams.AUTHKEY to "k")))
        assertNull(ScriptPolicy.writtenFor(mapOf(ScriptParams.MIC to "true")))
    }

    // -- intake limits --------------------------------------------------------

    @Test
    fun intakeDropsWhatIsNotAParameter() {
        val long = "x".repeat(ScriptParams.MAX_VALUE_LENGTH + 1)
        val c = ScriptCommand.build(
            ScriptActionType.SET,
            listOf(
                "MIC" to " true ",
                ScriptParams.IFACE to long,
                "android.intent.extra.REFERRER" to "x",
                ScriptParams.TOKEN to "should-not-be-a-param"
            ),
            "t"
        )
        assertEquals(mapOf(ScriptParams.MIC to "true"), c.params)
        assertEquals(listOf(ScriptParams.IFACE), c.rejectedKeys)
        assertEquals("t", c.token)
    }

    @Test
    fun intakeCapsTheNumberOfParameters() {
        val many = (0 until ScriptParams.MAX_PARAMS + 5).map { ScriptParams.MIC to "true" } +
            ScriptParams.ALL.map { it to "1" }
        val c = ScriptCommand.build(ScriptActionType.SET, many, null)
        assertTrue(c.params.size <= ScriptParams.MAX_PARAMS)
    }

    @Test
    fun overlongTokenIsDropped() {
        val c = ScriptCommand.build(ScriptActionType.STOP, emptyList(), "t".repeat(ScriptParams.MAX_TOKEN_LENGTH + 1))
        assertNull(c.token)
    }

    @Test
    fun validators() {
        assertEquals("Auto", ScriptParams.parseIface("auto"))
        assertEquals("wlan0", ScriptParams.parseIface("wlan0"))
        assertNull(ScriptParams.parseIface("wlan0; rm -rf /"))
        assertEquals(ScriptParams.PAIR_LAST, ScriptParams.parsePairRef("LAST"))
        assertEquals("Living room", ScriptParams.parsePairRef(" Living room "))
        assertNull(ScriptParams.parsePairRef("bad\u0000name"))
        assertNull(ScriptParams.parsePairRef("n".repeat(65)))
        assertNull(ScriptParams.parseOpusFrame("100"))
        assertEquals(960, ScriptParams.parseOpusFrame("960"))
    }

    // -- choosing the paired server ------------------------------------------

    private fun pair(slot: Int, name: String, suspect: Boolean = false) =
        Wfas3PairInfo(slot, name, 0, if (suspect) W3.PF_SUSPECT else 0)

    @Test
    fun lastPairIsUsed() {
        val pairs = listOf(pair(0, "Desk"), pair(1, "Kitchen"))
        assertEquals(V3Target.Found(1, "Kitchen"), V3Target.resolve(pairs, 1, null))
        assertEquals(V3Target.Found(1, "Kitchen"), V3Target.resolve(pairs, 1, ScriptParams.PAIR_LAST))
    }

    @Test
    fun aSinglePairNeedsNoName() {
        assertEquals(V3Target.Found(3, "Desk"), V3Target.resolve(listOf(pair(3, "Desk")), -1, null))
    }

    /** Several pairs, none named, none used last: never a guess. */
    @Test
    fun severalPairsWithoutANameAreRefused() {
        assertEquals(V3Target.Choose, V3Target.resolve(listOf(pair(0, "A"), pair(1, "B")), -1, null))
    }

    @Test
    fun namesAreMatchedAndAmbiguityRefused() {
        val pairs = listOf(pair(0, "Desk"), pair(1, "desk"), pair(2, "Kitchen"))
        assertEquals(V3Target.Found(2, "Kitchen"), V3Target.resolve(pairs, -1, "kitchen"))
        assertEquals(V3Target.Ambiguous("Desk"), V3Target.resolve(pairs, -1, "Desk"))
        assertEquals(V3Target.Unknown("Hall"), V3Target.resolve(pairs, -1, "Hall"))
    }

    @Test
    fun suspectPairsAreNotConnected() {
        val pairs = listOf(pair(0, "Desk", suspect = true), pair(1, "Kitchen"))
        assertEquals(V3Target.Suspect("Desk"), V3Target.resolve(pairs, 0, null))
        assertEquals(V3Target.Suspect("Desk"), V3Target.resolve(pairs, -1, "Desk"))
        // Last pair suspect is reported, not silently replaced by another server.
        assertEquals(V3Target.Found(1, "Kitchen"), V3Target.resolve(pairs, -1, null))
    }

    @Test
    fun noPairs() {
        assertEquals(V3Target.NoPairs, V3Target.resolve(emptyList(), 0, null))
    }
}
