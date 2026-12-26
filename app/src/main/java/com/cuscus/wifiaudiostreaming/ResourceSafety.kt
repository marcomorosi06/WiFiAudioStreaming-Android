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

import android.media.MediaCodec
import android.media.MediaFormat
import java.io.Closeable

/**
 * [apply] for something that has just been opened: if [block] fails, it is
 * closed before the exception goes on. With a plain apply nobody would hold it
 * any more, and a socket opened again every few seconds would add up.
 */
internal inline fun <T : Closeable> T.applyOrClose(block: T.() -> Unit): T {
    try {
        block()
    } catch (e: Throwable) {
        runCatching { close() }
        throw e
    }
    return this
}

/**
 * Configure and start a codec, releasing it if the phone refuses the format:
 * the system has few of them, shared by every app.
 */
internal fun MediaCodec.startOrRelease(format: MediaFormat, flags: Int) {
    try {
        configure(format, null, null, flags)
        start()
    } catch (e: Exception) {
        release()
        throw e
    }
}
