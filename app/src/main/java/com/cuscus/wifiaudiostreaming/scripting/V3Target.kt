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

import com.cuscus.wifiaudiostreaming.wfas3.Wfas3PairInfo

/**
 * Which paired server a WFAS v3 command means.
 *
 * A v3 server is chosen by its pairing, never by an address alone: an address
 * changes with the network and says nothing about who answers there. A
 * command names the pairing as the app shows it, or says "last". When the
 * choice is not certain the command is refused with the reason; it never
 * guesses between two servers.
 *
 * Pure, for unit tests.
 */
sealed interface V3Target {
    data class Found(val slot: Int, val name: String) : V3Target
    /** Nothing paired yet. */
    object NoPairs : V3Target
    /** No pairing has that name. */
    data class Unknown(val name: String) : V3Target
    /** More than one pairing has that name. */
    data class Ambiguous(val name: String) : V3Target
    /** The pairing is paused as a precaution (WFAS v3, 9.6): pair again. */
    data class Suspect(val name: String) : V3Target
    /** Several pairings, none named and none used last: the command must say which. */
    object Choose : V3Target

    companion object {
        fun displayName(p: Wfas3PairInfo): String = p.name.trim().ifEmpty { "?" }

        /**
         * [ref] is [ScriptParams.PAIR] already validated: a name, [ScriptParams.PAIR_LAST],
         * or null (the same as last). [lastPair] is the slot used last, -1 if none.
         */
        fun resolve(pairs: List<Wfas3PairInfo>, lastPair: Int, ref: String?): V3Target {
            if (pairs.isEmpty()) return NoPairs
            if (ref == null || ref == ScriptParams.PAIR_LAST) {
                pairs.firstOrNull { it.slot == lastPair }?.let { p ->
                    return if (p.suspect) Suspect(displayName(p)) else Found(p.slot, displayName(p))
                }
                val usable = pairs.filterNot { it.suspect }
                return when {
                    usable.size == 1 -> Found(usable[0].slot, displayName(usable[0]))
                    usable.isEmpty() -> Suspect(displayName(pairs[0]))
                    else -> Choose
                }
            }
            val matches = pairs.filter { it.name.trim().equals(ref, ignoreCase = true) }
            return when {
                matches.isEmpty() -> Unknown(ref)
                matches.size > 1 -> Ambiguous(ref)
                matches[0].suspect -> Suspect(displayName(matches[0]))
                else -> Found(matches[0].slot, displayName(matches[0]))
            }
        }
    }
}
