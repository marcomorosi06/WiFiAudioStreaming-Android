/*
 * Copyright (c) 2026 Marco Morosi
 *
 * Licensed under the EUPL, Version 1.2 or – as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 *
 * https://joinup.ec.europa.eu/software/page/eupl
 */

package com.cuscus.wifiaudiostreaming.snapcast

import com.cuscus.wifiaudiostreaming.AppLog


/**
 * The log of the Snapcast client, through AppLog (off unless turned on in the settings).
 *
 * It exists for one reason: the network files are the same as the desktop
 * app's, where the log is called AppDebug. Keeping the only translation here
 * leaves the rest of the file identical line by line, so the two versions
 * can still be compared at a glance.
 */
internal object SnapLog {
    private const val TAG = "Snapcast"
    fun d(msg: String) = AppLog.d(TAG, msg)
}
