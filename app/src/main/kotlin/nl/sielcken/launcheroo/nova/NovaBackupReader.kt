package nl.sielcken.launcheroo.nova

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Reads a ".novabackup" file. Returns null when it is not one. */
fun readNovaBackup(context: Context, uri: Uri): NovaBackup? {
    val database = File.createTempFile("nova", ".db", context.cacheDir)
    return try {
        var settings: Map<String, String>? = null
        var hasDatabase = false
        ZipInputStream(context.contentResolver.openInputStream(uri) ?: return null).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                when (entry.name) {
                    "nova.xml" -> settings = readSettings(zip.readBytes().inputStream())
                    "nova.db" -> {
                        database.outputStream().use(zip::copyTo)
                        hasDatabase = true
                    }
                }
            }
        }
        if (!hasDatabase) return null
        SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            NovaBackup(settings ?: return null, readItems(db), readDrawerFolders(db), readHiddenApps(db), readEdits(db))
        }
    } catch (_: IOException) {
        null
    } catch (_: XmlPullParserException) {
        null
    } catch (_: SQLiteException) {
        null
    } catch (_: SecurityException) {
        null
    } finally {
        SQLiteDatabase.deleteDatabase(database)
    }
}

/** Android's own settings format: text is inside the tag, other values are in "value". */
private fun readSettings(input: InputStream): Map<String, String> {
    val parser = Xml.newPullParser().apply { setInput(input, null) }
    val values = HashMap<String, String>()
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (parser.eventType != XmlPullParser.START_TAG) continue
        val name = parser.getAttributeValue(null, "name") ?: continue
        when (parser.name) {
            "string" -> values[name] = parser.nextText()
            "int", "long", "float", "boolean" -> values[name] = parser.getAttributeValue(null, "value") ?: continue
        }
    }
    return values
}

private fun readItems(db: SQLiteDatabase): List<NovaItem> = db.rawQuery(
    "SELECT _id, title, intent, container, screen, cellX, cellY, spanX, spanY, itemType, appWidgetProvider, " +
        "flingUpIntent, profileId, rank FROM favorites WHERE container IS NOT NULL",
    null,
).use { row ->
    row.toList {
        NovaItem(
            id = getLong(0),
            title = getString(1).orEmpty(),
            intent = getString(2),
            container = getLong(3),
            screen = getInt(4),
            cellX = getFloat(5),
            cellY = getFloat(6),
            spanX = getFloat(7),
            spanY = getFloat(8),
            type = getInt(9),
            widget = getString(10),
            swipeUpIntent = getString(11),
            profile = getLong(12),
            rank = getInt(13),
        )
    }
}

private fun readDrawerFolders(db: SQLiteDatabase): List<NovaDrawerFolder> = db.rawQuery(
    "SELECT _id, title FROM drawer_groups WHERE groupType = 'FOLDER_APP_GROUP' ORDER BY title COLLATE NOCASE",
    null,
).use { row -> row.toList { NovaDrawerFolder(getLong(0), getString(1).orEmpty()) } }

/** Hidden apps are in a group without a row of its own. They are written as "package/class#profile". */
private fun readHiddenApps(db: SQLiteDatabase): List<NovaApp> = ifPresent {
    db.rawQuery("SELECT component FROM appgroups WHERE groupId = -1 AND component IS NOT NULL", null).use { row ->
        row.toList {
            val text = getString(0)
            fullComponent(text.substringBefore('#'))?.let { NovaApp(it, text.substringAfter('#', "").toLongOrNull() ?: -1) }
        }.filterNotNull()
    }
}

private fun readEdits(db: SQLiteDatabase): List<NovaEdit> = ifPresent {
    // An icon is a link that ends in the number of its row.
    db.rawQuery(
        "SELECT componentName, profileId, title, icon FROM allapps LEFT JOIN customIcons " +
            "ON customIconSource LIKE '%/customIcons/' || customIcons._id AND length(icon) < 1000000 " +
            "WHERE componentName IS NOT NULL",
        null,
    ).use { row ->
        row.toList {
            fullComponent(getString(0))?.let { NovaEdit(NovaApp(it, getLong(1)), getString(2), getBlob(3)) }
        }.filterNotNull()
    }
}

/** Older backups do not have every table. */
private fun <T> ifPresent(read: () -> List<T>): List<T> = try {
    read()
} catch (_: SQLiteException) {
    emptyList()
}

private fun <T> Cursor.toList(read: Cursor.() -> T): List<T> = buildList { while (moveToNext()) add(read()) }
