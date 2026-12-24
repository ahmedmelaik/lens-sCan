package com.lensscan.app

import androidx.test.platform.app.InstrumentationRegistry
import com.lensscan.app.data.PhotoSource
import com.lensscan.app.data.Store
import com.lensscan.app.data.Texts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Test
import java.io.File

class SeedTest {
    @Test
    fun seed() {
        val ins = InstrumentationRegistry.getInstrumentation()
        val app = ins.targetContext
        val f = File(app.cacheDir, "a.jpg")
        ins.context.assets.open("arabic.jpg").use { i -> f.outputStream().use { i.copyTo(it) } }
        runBlocking { withContext(Dispatchers.Main) { Store.add(app, Store.create("a"), PhotoSource.Local(f)) } }
        Thread.sleep(45_000)
        var n = 0
        ins.runOnMainSync { n = Store.docs[0].pages.count { Texts.of(it) != null } }
        check(n == 1)
    }
}
