package dev.jw.tvhome.art

/** One picture the screen can show: a built-in painting or something uploaded from a phone. */
class ArtItem(
    val id: String,
    val title: String,
    val artist: String,
    val year: String,
    val source: String,
    val licence: String,
    val builtIn: Boolean,
)

/** A painting shipped inside the app, with its credit (shown on the phone page and in About, never on the art screen). */
class BuiltIn(
    val id: String,
    val title: String,
    val artist: String,
    val year: String,
    val source: String,
    val licence: String,
    /** The file in `res/drawable-nodpi`, used by the Mac dev runner. */
    val fileName: String,
) {
    fun toItem() = ArtItem(id, title, artist, year, source, licence, builtIn = true)
}

object BuiltIns {
    /** In rotation order. The first one is the default. */
    val all = listOf(
        BuiltIn(
            "church-el-rio-de-luz", "El Rio de Luz (The River of Light)", "Frederic Edwin Church", "1877",
            "National Gallery of Art, Washington (1965.14.1), https://www.nga.gov/artworks/50299",
            "CC0 1.0 (NGA Open Data Program)", "church_el_rio_de_luz.jpg",
        ),
        BuiltIn(
            "inness-tiber-perugia", "View of the Tiber near Perugia", "George Inness", "1872-1874",
            "National Gallery of Art, Washington (1973.16.1), https://www.nga.gov/artworks/53813",
            "CC0 1.0 (NGA Open Data Program)", "inness_tiber_perugia.jpg",
        ),
        BuiltIn(
            "bierstadt-lake-lucerne", "Lake Lucerne", "Albert Bierstadt", "1858",
            "National Gallery of Art, Washington (1990.50.1), https://www.nga.gov/artworks/71503",
            "CC0 1.0 (NGA Open Data Program)", "bierstadt_lake_lucerne.jpg",
        ),
        BuiltIn(
            "cole-view-of-florence", "View of Florence", "Thomas Cole", "1837",
            "Cleveland Museum of Art (1961.39), https://clevelandart.org/art/1961.39",
            "CC0 (Cleveland Museum of Art Open Access)", "view_of_florence.jpg",
        ),
    )
    val DEFAULT_ID = all.first().id
}

/**
 * Who made an uploaded picture and where it comes from, sent with the upload (e.g. a public-domain painting from
 * The Met). Each field is trimmed, stripped of control characters and cut to [MAX] characters.
 */
class Credit(title: String, artist: String = "", year: String = "", source: String = "", licence: String = "") {
    val title = clean(title)
    val artist = clean(artist)
    val year = clean(year)
    val source = clean(source)
    val licence = clean(licence)

    /** Nothing worth showing: no title. */
    val isEmpty get() = title.isEmpty()

    companion object {
        const val MAX = 200
        private fun clean(s: String) = s.filterNot { it.isISOControl() }.trim().take(MAX)
    }
}

sealed class UploadResult {
    class Added(val item: ArtItem) : UploadResult()
    /** Not a picture we can read (only JPEG, PNG and WebP, checked by decoding), or absurdly large. */
    object BadImage : UploadResult()
    object TooMany : UploadResult()
}

/** What the phone page can do. Everything the HTTP side knows about the pictures goes through here. */
interface ArtStore {
    fun list(): List<ArtItem>
    fun current(): String
    fun rotation(): Boolean
    fun setRotation(on: Boolean)

    /** The mat colour, opaque ARGB. [Mat.DEFAULT_COLOR] until the owner picks one. */
    fun matColor(): Int
    fun setMatColor(color: Int)

    /** False if [id] is not in [list]. A pick from the phone counts as today's change. */
    fun setCurrent(id: String): Boolean

    /** About 480 px wide JPEG, made once and cached. Null for an unknown id. */
    fun thumbnail(id: String): ByteArray?

    /** [credit] names an uploaded painting (title, artist, museum); without one it is "Your picture". */
    fun addUpload(bytes: ByteArray, credit: Credit? = null): UploadResult

    /** Uploads only. False for a built-in or an unknown id. */
    fun delete(id: String): Boolean
}

/** Decoding and resizing. Android uses BitmapFactory; the Mac dev runner and the tests use ImageIO. */
interface ImageCodec {
    /** Decode [bytes] (JPEG, PNG or WebP only), scale to cover width x height, centre crop, return a JPEG. Null if it can't. */
    fun coverJpeg(bytes: ByteArray, width: Int, height: Int): ByteArray?

    /** The same picture [width] px wide, as a JPEG. Null if it can't be read. */
    fun thumbnailJpeg(bytes: ByteArray, width: Int): ByteArray?
}
