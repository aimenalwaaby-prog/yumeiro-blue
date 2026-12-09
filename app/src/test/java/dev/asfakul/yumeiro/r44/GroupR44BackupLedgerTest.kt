package dev.asfakul.yumeiro.r44

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.backup.BackupMeta
import dev.asfakul.yumeiro.backup.BackupStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r44 N16: the backup ledger (every backup file the app wrote) and how cleaning merges it with the listing. */
@RunWith(RobolectricTestRunner::class)
class GroupR44BackupLedgerTest {
    private fun item(n: String, t: Long, u: String = "content://x/$n") = BackupStore.Item(Uri.parse(u), n, 10, t, BackupStore.Where.DOWNLOADS)

    @Test fun ledgerKeepsTracksAndForgets() {
        val c = ApplicationProvider.getApplicationContext<android.content.Context>()
        val a = item("yumeiro-auto-1.zip", 1); val b = item("yumeiro-auto-2.zip", 2)
        BackupMeta.track(c, a); BackupMeta.track(c, b); BackupMeta.track(c, a)
        assertEquals(listOf(b, a), BackupMeta.ledger(c))
        BackupMeta.untrack(c, listOf(a.uri))
        assertEquals(listOf(b), BackupMeta.ledger(c))
    }

    @Test fun mergedAddsOnlyFilesTheListingMissed() {
        val seen = listOf(item("yumeiro-auto-3.zip", 3), item("yumeiro-auto-2.zip", 2))
        val tracked = listOf(item("yumeiro-auto-3.zip", 3), item("yumeiro-auto-2.zip", 2, "content://other/2"), item("yumeiro-auto-1.zip", 1))
        val m = BackupStore.merged(seen, tracked)
        assertEquals(listOf("yumeiro-auto-3.zip", "yumeiro-auto-2.zip", "yumeiro-auto-1.zip"), m.map { it.name })
        assertEquals(listOf("yumeiro-auto-1.zip"), BackupStore.pruneList(m, "auto", 2).map { it.name })
    }
}
