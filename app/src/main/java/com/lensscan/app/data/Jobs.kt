package com.lensscan.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** Work that must finish even when its screen is closed. Runs on the main thread; the heavy parts move off it themselves. */
object Jobs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun launch(block: suspend CoroutineScope.() -> Unit) = scope.launch(block = block)

    fun <T> async(block: suspend CoroutineScope.() -> T): Deferred<T> = scope.async(block = block)
}
