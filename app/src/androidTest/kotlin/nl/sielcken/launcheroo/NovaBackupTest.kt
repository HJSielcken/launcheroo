package nl.sielcken.launcheroo

import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import nl.sielcken.launcheroo.nova.NovaApp
import nl.sielcken.launcheroo.nova.NovaBackup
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

    private fun database(complete: Boolean): ByteArray {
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
            if (complete) {
                db.execSQL("CREATE TABLE appgroups (_id INTEGER PRIMARY KEY, groupId INTEGER, component TEXT)")
                db.execSQL("INSERT INTO appgroups VALUES (1, -1, 'com.a/com.a.Main#-1'), (2, 2, 'com.b/com.b.Main#-1')")
                db.execSQL("CREATE TABLE allapps (_id INTEGER PRIMARY KEY, componentName TEXT, profileId INTEGER, title TEXT, customIconSource TEXT)")
                db.execSQL("INSERT INTO allapps VALUES (1, 'com.a/.Main', -1, 'Mine', NULL), (2, 'com.b/.Main', -1, NULL, 'x://y/customIcons/12')")
                db.execSQL("CREATE TABLE customIcons (_id INTEGER PRIMARY KEY, icon BLOB)")
                db.execSQL("INSERT INTO customIcons VALUES (2, x'00'), (12, x'0102')")
            }
        }
        return database.readBytes().also { SQLiteDatabase.deleteDatabase(database) }
    }

    private fun backup(complete: Boolean): NovaBackup {
        val settings = "<map><int name=\"dock_grid_cols\" value=\"4\" /><string name=\"theme\">a&amp;b</string></map>"
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("nova.xml"))
            zip.write(settings.encodeToByteArray())
            zip.putNextEntry(ZipEntry("nova.db"))
            zip.write(database(complete))
        }
        return assertNotNull(readNovaBackup(context, Uri.fromFile(file)))
    }

    @Test
    fun hiddenAndEditedAppsAreRead() {
        val backup = backup(complete = true)
        assertEquals(listOf(NovaApp("com.a/com.a.Main", -1)), backup.hiddenApps)
        val (named, drawn) = backup.editedApps
        assertEquals("Mine" to null, named.name to named.icon)
        assertEquals("com.b/com.b.Main", drawn.app.component)
        assertEquals(listOf<Byte>(1, 2), drawn.icon?.toList())
    }

    @Test
    fun aBackupIsRead() {
        val backup = backup(complete = false)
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
