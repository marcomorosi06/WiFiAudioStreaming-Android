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

package com.cuscus.wifiaudiostreaming

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Hands the captured audio to every listener: each one has a queue of its own
 * and gets all of it. With one queue for all, two browsers would take turns and
 * each would hear only a part.
 *
 * A listener that does not keep up loses its oldest audio and nobody else's.
 * With no listener nothing is kept, so a new one starts from the present.
 */
class PcmFanOut(private val slots: Int) {
    private val queues = CopyOnWriteArrayList<ArrayBlockingQueue<ByteArray>>()

    fun open(): ArrayBlockingQueue<ByteArray> = ArrayBlockingQueue<ByteArray>(slots).also { queues.add(it) }

    fun close(queue: ArrayBlockingQueue<ByteArray>) {
        // By identity: two empty queues are never the same listener.
        queues.removeIf { it === queue }
        queue.clear()
    }

    fun closeAll() { for (q in queues) close(q) }

    /** The block is shared, not copied: nobody may change it after this. */
    fun offer(block: ByteArray) {
        for (q in queues) while (!q.offer(block)) q.poll()
    }
}
