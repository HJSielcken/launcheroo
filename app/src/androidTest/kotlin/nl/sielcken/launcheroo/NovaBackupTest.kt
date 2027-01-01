package nl.sielcken.launcheroo

import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import nl.sielcken.launcheroo.nova.NovaDrawerFolder
import nl.sielcken.launcheroo.nova.NovaItem
import nl.sielcken.launcheroo.nova.readNovaBackup
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Reads a made-up backup file. */
@RunWith(AndroidJUnit4::class)
class NovaBackupTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val file = File(context.cacheDir, "test.novabackup")

    @After
    fun deleteFile() {
        file.delete()
    }

    private fun database(): ByteArray {
        val database = File(context.cacheDir, "made-up.db")
        SQLiteDatabase.openOrCreateDatabase(database, null).use { db ->
            db.execSQL(
                "CREATE TABLE favorites (_id INTEGER PRIMARY KEY, title TEXT, intent TEXT, container INTEGER, " +
                    "screen INTEGER, cellX REAL, cellY REAL, spanX REAL, spanY REAL, itemType INTEGER, " +
                    "appWidgetProvider TEXT, flingUpIntent TEXT, profileId INTEGER, rank INTEGER)",
            )
            db.execSQL("INSERT INTO favorites VALUES (1, 'Clock', NULL, -100, 0, 0.5, 1, 3, 1.5, 4, 'com.a/.Clock', NULL, -1, 0)")
            db.execSQL("INSERT INTO favorites VALUES (2, NULL, NULL, NULL, 5, NULL, NULL, 4, 7, -1, NULL, NULL, -1, 0)")
            db.execSQL("CREATE TABLE drawer_groups (_id INTEGER PRIMARY KEY, title TEXT, groupType TEXT)")
            db.execSQL("INSERT INTO drawer_groups VALUES (1, 'Apps', 'TAB_APPS'), (2, 'Games', 'FOLDER_APP_GROUP')")
        }
        return database.readBytes().also { SQLiteDatabase.deleteDatabase(database) }
    }

    @Test
    fun aBackupIsRead() {
        val settings = "<map><int name=\"dock_grid_cols\" value=\"4\" /><string name=\"theme\">a&amp;b</string></map>"
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("nova.xml"))
            zip.write(settings.encodeToByteArray())
            zip.putNextEntry(ZipEntry("nova.db"))
            zip.write(database())
        }
        val backup = assertNotNull(readNovaBackup(context, Uri.fromFile(file)))
        assertEquals(mapOf("dock_grid_cols" to "4", "theme" to "a&b"), backup.settings)
        assertEquals(listOf(NovaDrawerFolder(2, "Games")), backup.drawerFolders)
        val widget = NovaItem(1, "Clock", null, -100, 0, 0.5f, 1f, 3f, 1.5f, 4, "com.a/.Clock", null, -1, 0)
        assertEquals(listOf(widget), backup.items)
    }

    @Test
    fun anotherFileIsRefused() {
        file.writeText("hello")
        assertNull(readNovaBackup(context, Uri.fromFile(file)))
    }
}
