/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 */

package com.cuscus.wifiaudiostreaming.scripting

import com.cuscus.wifiaudiostreaming.scripting.ScriptParams as P

/**
 * Which parameters a command may carry, for the protocol generation in use.
 *
 * WFAS v3 commands are strict. A command with a WFAS v2 parameter, an unknown
 * parameter or a value out of range is refused as a whole, never run in part:
 * an automation that does something other than what was written is worse
 * than one that stops and says why. A v3 command also cannot:
 *  - pair, unpair or change what a pairing may do;
 *  - open the server to new devices, or change whether pairing asks first;
 *  - switch the app to WFAS v2;
 *  - carry any secret (keys, codes, PINs).
 * Those stay in the app, in front of the user.
 *
 * WFAS v2 commands keep their legacy behaviour: what they always accepted
 * they still accept, and a value out of range still reads as absent. They are
 * refused only when they carry WFAS v3 parameters, which v2 would silently
 * ignore.
 *
 * Pure: no Android, no I/O, so every rule here is covered by unit tests.
 */
object ScriptPolicy {

    enum class Generation { V2, V3 }

    /** Parameters that only mean something with WFAS v2. */
    val V2_ONLY: Set<String> = setOf(P.PORT, P.MICPORT, P.AUTHMODE, P.AUTHKEY, P.MODE)

    /** Parameters that only mean something with WFAS v3. */
    val V3_ONLY: Set<String> = setOf(P.PAIR, P.CODEC, P.OPUSKBPS, P.OPUSFRAME, P.LATENCY, P.SYNC)

    private val SNAPCAST = setOf(P.SNAPCAST, P.SNAPCASTPORT, P.SNAPCASTCTRLPORT, P.SNAPCASTCODEC)

    private val V3_SERVER = setOf(
        P.INTERNAL, P.MIC, P.SAMPLERATE, P.CHANNELS, P.BUFFER, P.MULTICAST,
        P.RTP, P.RTPPORT, P.HTTP, P.HTTPPORT, P.IFACE,
        P.USB, P.USBLATENCY, P.WFASMODE,
        P.CODEC, P.OPUSKBPS, P.OPUSFRAME, P.LATENCY, P.SYNC
    ) + SNAPCAST

    private val V3_CONNECT = setOf(P.PAIR, P.IP, P.CLIENTMIC, P.USB, P.USBLATENCY)

    private val V3_SET = setOf(
        P.INTERNAL, P.MIC, P.SAMPLERATE, P.CHANNELS, P.BUFFER, P.MULTICAST,
        P.RTP, P.RTPPORT, P.HTTP, P.HTTPPORT, P.HTTPSAFARI, P.IFACE, P.CLIENTIP,
        P.USB, P.USBLATENCY, P.WFASMODE, P.AUTOCONNECT, P.CONNSOUND, P.DISCSOUND,
        P.CLIENTMIC, P.CODEC, P.OPUSKBPS, P.OPUSFRAME, P.LATENCY, P.SYNC
    )

    private val V3_USB = setOf(P.USB, P.USBLATENCY, P.WFASMODE)

    /** What a v3 command of [action] may carry. */
    fun allowedV3(action: ScriptActionType): Set<String> = when (action) {
        ScriptActionType.START_SERVER, ScriptActionType.TOGGLE -> V3_SERVER
        ScriptActionType.CONNECT -> V3_CONNECT
        ScriptActionType.SET -> V3_SET
        ScriptActionType.USB -> V3_USB
        ScriptActionType.STOP -> emptySet()
    }

    sealed interface Result {
        object Allowed : Result
        /** WFAS v2 parameters in a command run with WFAS v3. */
        data class NeedsV2(val keys: List<String>) : Result
        /** WFAS v3 parameters in a command run with WFAS v2. */
        data class NeedsV3(val keys: List<String>) : Result
        /** Unknown parameters, or ones that this action does not take. */
        data class Unknown(val keys: List<String>) : Result
        /** Values out of range or of the wrong kind. Only names, never values. */
        data class BadValues(val keys: List<String>) : Result
    }

    fun check(command: ScriptCommand, generation: Generation): Result = when (generation) {
        Generation.V2 -> {
            val v3Keys = command.params.keys.filter { it in V3_ONLY }.sorted()
            if (v3Keys.isNotEmpty()) Result.NeedsV3(v3Keys) else Result.Allowed
        }
        Generation.V3 -> checkV3(command)
    }

    private fun checkV3(command: ScriptCommand): Result {
        val keys = command.params.keys
        val v2Keys = keys.filter { it in V2_ONLY }.sorted()
        if (v2Keys.isNotEmpty()) return Result.NeedsV2(v2Keys)
        val allowed = allowedV3(command.action)
        val unknown = (command.rejectedKeys + keys.filter { it !in allowed }).distinct().sorted()
        if (unknown.isNotEmpty()) return Result.Unknown(unknown)
        val bad = command.params.filter { (k, v) -> !P.isValid(k, v) }.keys.sorted()
        if (bad.isNotEmpty()) return Result.BadValues(bad)
        return Result.Allowed
    }

    /**
     * The generation a saved script was written for, from what it carries;
     * null when it fits both. Used to mark scripts in the library.
     */
    fun writtenFor(params: Map<String, String>): Generation? = when {
        params.keys.any { it in V3_ONLY } -> Generation.V3
        params.keys.any { it in V2_ONLY } -> Generation.V2
        else -> null
    }
}
