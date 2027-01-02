package nl.sielcken.launcheroo.apps

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.Log
import android.util.Xml
import androidx.core.graphics.createBitmap
import org.xmlpull.v1.XmlPullParser
import java.io.IOException

private val ICON_PACK_ACTIONS = listOf(
    "com.novalauncher.THEME",
    "org.adw.launcher.THEMES",
    "com.gau.go.launcherex.theme",
)

/** Package name and label of every installed icon pack. */
fun installedIconPacks(packages: PackageManager): List<Pair<String, String>> = ICON_PACK_ACTIONS
    .flatMap { packages.queryIntentActivities(Intent(it), 0) }
    .map { it.activityInfo.packageName to it.activityInfo.applicationInfo.loadLabel(packages).toString() }
    .distinctBy { it.first }
    .sortedBy { it.second.lowercase() }

/** Turns "ComponentInfo{package/class}" into the full "package/class", or null for other texts. */
fun parseComponent(text: String): String? {
    val (packageName, className) = text.substringAfter('{', "").substringBefore('}')
        .split('/').takeIf { it.size == 2 && it.none(String::isBlank) } ?: return null
    return "$packageName/" + if (className.startsWith('.')) packageName + className else className
}

/** An icon pack in the ADW format, which Nova and nearly every pack use. */
@SuppressLint("DiscouragedApi") // Packs refer to their images by name.
class IconPack private constructor(private val resources: Resources, private val packageName: String) {
    private val names = HashMap<String, String>()
    private val backs = ArrayList<String>()
    private val masks = ArrayList<String>()
    private val fronts = ArrayList<String>()
    private var scale = 1f

    /** The pack's own icon for an app. */
    fun iconFor(component: String, densityDpi: Int): Drawable? = names[component]?.let { drawable(it, densityDpi) }

    /** Names of all images that are used for an app. */
    fun images(): List<String> =
        names.values.distinct().filter { resources.getIdentifier(it, "drawable", packageName) != 0 }

    val restylesOthers get() = backs.isNotEmpty() || masks.isNotEmpty() || fronts.isNotEmpty()

    /** Gives an app without its own icon the shape and background of the pack. */
    fun restyle(component: String, icon: Bitmap, densityDpi: Int): Bitmap {
        val size = icon.width
        val whole = Rect(0, 0, size, size)
        val result = createBitmap(size, size)
        val canvas = Canvas(result)
        val inset = (size * (1 - scale) / 2).toInt()
        canvas.drawBitmap(
            icon, null, Rect(inset, inset, size - inset, size - inset), Paint(Paint.FILTER_BITMAP_FLAG),
        )
        // The same app always gets the same background.
        fun layer(from: List<String>, mode: PorterDuff.Mode) {
            if (from.isEmpty()) return
            val image = drawable(from[component.hashCode().mod(from.size)], densityDpi) ?: return
            canvas.saveLayer(null, Paint().apply { xfermode = PorterDuffXfermode(mode) })
            image.bounds = whole
            image.draw(canvas)
            canvas.restore()
        }
        layer(masks, PorterDuff.Mode.DST_OUT)
        layer(backs, PorterDuff.Mode.DST_OVER)
        layer(fronts, PorterDuff.Mode.SRC_OVER)
        return result
    }

    private fun drawable(name: String, densityDpi: Int) = drawable(resources, packageName, name, densityDpi)

    private fun read(parser: XmlPullParser) {
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            when (parser.name) {
                "item" -> {
                    val component = parser.getAttributeValue(null, "component")?.let(::parseComponent) ?: continue
                    names.putIfAbsent(component, parser.getAttributeValue(null, "drawable") ?: continue)
                }
                "iconback" -> backs += images(parser)
                "iconmask" -> masks += images(parser)
                "iconupon" -> fronts += images(parser)
                "scale" -> scale = parser.getAttributeValue(null, "factor")?.toFloatOrNull()?.coerceIn(0.2f, 1.5f) ?: 1f
            }
        }
    }

    private fun images(parser: XmlPullParser) = (0 until parser.attributeCount)
        .filter { parser.getAttributeName(it).startsWith("img") }
        .map(parser::getAttributeValue)

    companion object {
        private fun drawable(resources: Resources, packageName: String, name: String, densityDpi: Int): Drawable? {
            val id = resources.getIdentifier(name, "drawable", packageName)
            return if (id == 0) null else try {
                resources.getDrawableForDensity(id, densityDpi, null)
            } catch (_: Resources.NotFoundException) {
                null
            }
        }

        /** One image, as "package/image", without reading the whole pack. */
        fun image(packages: PackageManager, name: String, densityDpi: Int): Drawable? = try {
            val packageName = name.substringBefore('/')
            drawable(packages.getResourcesForApplication(packageName), packageName, name.substringAfter('/'), densityDpi)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

        /** Reads a pack. Returns null when it is not installed or has no icon list. */
        fun load(packages: PackageManager, packageName: String): IconPack? = try {
            val resources = packages.getResourcesForApplication(packageName)
            val pack = IconPack(resources, packageName)
            val id = resources.getIdentifier("appfilter", "xml", packageName)
            if (id != 0) {
                resources.getXml(id).use(pack::read)
            } else {
                resources.assets.open("appfilter.xml").use { file ->
                    pack.read(Xml.newPullParser().apply { setInput(file, null) })
                }
            }
            pack
        } catch (e: PackageManager.NameNotFoundException) {
            null.also { Log.w("Launcheroo", "Icon pack is not installed", e) }
        } catch (e: IOException) {
            null.also { Log.w("Launcheroo", "Icon pack has no icon list", e) }
        } catch (e: org.xmlpull.v1.XmlPullParserException) {
            null.also { Log.w("Launcheroo", "Icon pack has a damaged icon list", e) }
        }
    }
}
