package at.stefl.quire

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import at.stefl.quire.pdf.PdfInfo
import at.stefl.quire.places.Address
import at.stefl.quire.places.CheckResult
import at.stefl.quire.places.PhoneFolder
import at.stefl.quire.places.Place
import at.stefl.quire.places.PlaceKind
import at.stefl.quire.places.Share
import at.stefl.quire.places.ShareReceiver
import at.stefl.quire.places.WebDav
import at.stefl.quire.places.WebDavUrls
import at.stefl.quire.scan.Look
import at.stefl.quire.scan.Page
import at.stefl.quire.scan.PageQuality
import at.stefl.quire.scan.PdfImport
import at.stefl.quire.scan.Scanner
import at.stefl.quire.scan.Sheet
import at.stefl.quire.store.Recent
import at.stefl.quire.store.Secrets
import at.stefl.quire.store.Settings
import at.stefl.quire.store.Store
import at.stefl.quire.upload.Uploads
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the Name & save sheet saves to. */
sealed interface Target {
    data object Phone : Target

    data class WebDavPlace(val place: Place) : Target

    data object Share : Target
}

/** What Undo of the snackbar puts back. */
private sealed interface Undo {
    /** The page [page] deleted from [index]. */
    data class Delete(val index: Int, val page: Page) : Undo

    /** The page [page] split in two: the halves [left] (its id) and [right]. */
    data class Split(val page: Page, val left: String, val right: String) : Undo
}

/** What the Saved screen shows. */
data class SavedResult(
    val name: String,
    val pages: Int,
    val bytes: Long,
    /** "Nextcloud › Scans", "This phone › Documents", or null after sharing. */
    val where: String?,
    val waiting: Boolean,
    val placeName: String,
    val uri: String?,
    /** The entry in "Recently saved" (null after sharing), to follow its upload. */
    val entryId: String? = null,
    /** True if some page has text: the PDF can be searched. */
    val searchable: Boolean = true,
)

/**
 * A photo of an import, or a page of a PDF ([pdf]): [page] is null while its page is being found or
 * drawn. [origin] is the file it came from (the pages of one PDF share it).
 */
data class ImportItem(
    val id: String,
    val page: Page?,
    val pdf: Boolean = false,
    val origin: String = id,
)

/** A short message for the snackbar: a string resource with an optional argument. */
data class Message(val text: Int, val arg: String? = null, val undo: Boolean = false)

/** What a check of a new place says (spec/places.md). */
enum class PlaceCheck {
    OK,
    AUTH,
    NO_ANSWER,
    MOVED,
    FOLDER,
    ADDRESS,
    HTTP_REFUSED,
    /** An HTTP address in a private network: the app asks first. */
    ASK_HTTP,
}

/**
 * The state of the app and what the screens do: the stack of screens, the document being made (its
 * pages, their look and text), importing, saving, the places and the settings.
 */
class QuireModel(
    application: Application,
    private val scene: ScreenshotScene?,
    /** What outlives the end of the app in the background: the screens, the sheet, the name. */
    private val state: SavedStateHandle,
) : AndroidViewModel(application) {
    private val context
        get() = getApplication<Application>()

    val store: Store = scene?.let { Store.memory(it.settings) } ?: (application as QuireApp).store

    val settings: StateFlow<Settings> = store.settings

    val clock: Clock = scene?.clock ?: Clock.systemDefaultZone()

    /** True in the demo mode of the store screenshots. */
    val demo: Boolean = scene != null

    /**
     * The pages being worked on live here until they are saved (AGENTS.md, "Files are the truth").
     */
    private val workDir =
        File(if (demo) context.cacheDir else context.filesDir, if (demo) "demo" else "work").apply {
            mkdirs()
        }

    val scanner = Scanner(context, workDir)

    val screens = mutableStateListOf<Screen>()

    val pages = mutableStateListOf<Page>()
    var documentLook by mutableStateOf(settings.value.look)

    /** The text of each page by [Page.textKey]. */
    val texts = mutableStateMapOf<String, List<TextLine>>()

    val textRead by derivedStateOf { pages.isNotEmpty() && pages.all { it.textKey in texts } }

    val imports = mutableStateListOf<ImportItem>()

    /**
     * The look at each page (spec/quality.md) by [Page.qualityKey]; not kept with the draft, so it
     * is done again after the app was ended.
     */
    val measures = mutableStateMapOf<String, PageQuality.Measure>()

    /**
     * The look Auto picked for each page (spec/looks.md) by [Page.autoKey]; not kept with the
     * draft, so it is picked again after the app was ended.
     */
    val autoLooks = mutableStateMapOf<String, Look>()

    var saveSheet by mutableStateOf(state[SHEET] ?: false)

    /** The name typed in the sheet (null: the suggestion), kept while the sheet is closed. */
    var typedName by mutableStateOf<String?>(state[NAME])

    var saving by mutableStateOf(false)
        private set

    /**
     * Protect with a password (Name & save, spec/pdf.md): for this document only. The password is
     * never kept: not in the saved state, and gone with the document.
     */
    var protect by mutableStateOf(false)
    var password by mutableStateOf("")
    var passwordAgain by mutableStateOf("")

    /** The password the PDF gets, or null: not protected (or not typed the same twice). */
    val chosenPassword: String?
        get() = password.takeIf { protect && it.isNotEmpty() && it == passwordAgain }

    /** A document given to the share sheet: done when an app is picked, else it stays. */
    private var sharing: Pair<List<Page>, SavedResult>? = null

    var saved by mutableStateOf<SavedResult?>(null)
        private set

    /** What Undo puts back: the last page deleted or split in two. */
    private var undo: Undo? = null

    /** Short messages for a snackbar. */
    private val messageChannel = Channel<Message>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    /** Asks the activity for the photo picker (the way in Import). */
    private val pickChannel = Channel<Unit>(Channel.CONFLATED)
    val photoPicks = pickChannel.receiveAsFlow()

    /** Intents the activity starts: the share sheet, opening a file. */
    private val intentChannel = Channel<Intent>(Channel.BUFFERED)
    val intents = intentChannel.receiveAsFlow()

    init {
        if (scene != null) {
            val document = scene.document(context)
            pages += document.pages
            imports += document.imports.map { ImportItem(it.id, it) }
            texts += document.texts
            screens += scene.screens
            saveSheet = scene.saveSheet
            saved = scene.saved
        } else {
            Draft.load(workDir)?.let { (draftPages, look) ->
                pages += draftPages
                documentLook = look
            }
            // Photos of no page of the draft (an import or an undo cut short by the end of the
            // app) are dropped.
            val kept = pages.flatMap { it.parts }.map { it.source.name }.toSet() + Draft.FILE
            workDir.listFiles()?.filter { it.name !in kept }?.forEach { it.delete() }
            // Copies of PDFs being imported and PDFs being written when the app was ended.
            File(context.cacheDir, Scanner.IMPORTS).deleteRecursively()
            File(context.cacheDir, PDFS).deleteRecursively()
            val restored = state.get<List<String>>(SCREENS)?.mapNotNull(Screen::of)?.filter(::shown)
            if (
                !restored.isNullOrEmpty() &&
                    restored.first().let { it == Screen.Home || it == Screen.Welcome }
            ) {
                screens += restored
            } else {
                screens += if (settings.value.welcomed) Screen.Home else Screen.Welcome
                if (pages.isNotEmpty()) screens += Screen.Pages
            }
            viewModelScope.launch {
                snapshotFlow { Triple(screens.map { it.key }, saveSheet, typedName) }
                    .collect { (keys, sheet, name) ->
                        state[SCREENS] = ArrayList(keys)
                        state[SHEET] = sheet
                        state[NAME] = name
                    }
            }
            viewModelScope.launch {
                ShareReceiver.events.collect {
                    sharing?.let { (document, result) -> finishSave(document, result) }
                }
            }
            viewModelScope.launch {
                snapshotFlow { pages.toList() to documentLook }
                    .collect { (list, look) ->
                        withContext(Dispatchers.IO) { Draft.save(workDir, list, look) }
                    }
            }
            viewModelScope.launch { readTexts() }
            viewModelScope.launch { measurePages() }
        }
        viewModelScope.launch { pickAutoLooks() }
    }

    /**
     * True if [screen], kept when the app was ended in the background, can be shown again: its page
     * is still there. The import and the Saved screen are not kept.
     */
    private fun shown(screen: Screen): Boolean =
        when (screen) {
            Screen.Import,
            Screen.Saved -> false
            Screen.Pages -> pages.isNotEmpty()
            is Screen.OnePage -> pages.any { it.id == screen.pageId }
            is Screen.Corners -> pages.any { it.id == screen.pageId }
            is Screen.Camera -> screen.retakeId == null || pages.any { it.id == screen.retakeId }
            else -> true
        }

    override fun onCleared() {
        scanner.close()
    }

    val screen: Screen
        get() = screens.last()

    fun push(screen: Screen) {
        screens += screen
    }

    fun back() {
        if (screens.size > 1) screens.removeAt(screens.lastIndex)
    }

    /** Back to [screen] if it is on the stack; else [screen] in place of the top. */
    private fun backTo(screen: Screen) {
        val index = screens.lastIndexOf(screen)
        if (index >= 0) {
            while (screens.size > index + 1) screens.removeAt(screens.lastIndex)
        } else {
            screens[screens.lastIndex] = screen
        }
    }

    fun finishWelcome() {
        viewModelScope.launch { store.update { it.copy(welcomed = true) } }
        screens.clear()
        screens += Screen.Home
        screens += Screen.Camera()
    }

    // The document.

    /** Home's Scan: the camera, for a new document or the one being made. */
    fun scan() {
        if (pages.isEmpty()) documentLook = settings.value.look
        push(Screen.Camera())
    }

    /** A photo of the camera: a new page, or the page it retakes. */
    fun captured(photo: File, retakeId: String?) {
        viewModelScope.launch {
            val page =
                try {
                    scanner.addPhoto(photo)
                } catch (e: Exception) {
                    photo.delete()
                    messageChannel.send(Message(R.string.photo_unreadable))
                    return@launch
                }
            if (retakeId == null) pages += page else replacePage(retakeId, page)
        }
    }

    /** [page] in place of the page [id] (a retake), or added if that page is gone. */
    private fun replacePage(id: String, page: Page) {
        val index = pages.indexOfFirst { it.id == id }
        if (index >= 0) {
            scanner.delete(pages[index])
            pages[index] = page
        } else {
            pages += page
        }
    }

    /**
     * A photo picked in the camera that retakes the page [retakeId]: it replaces the page, and the
     * camera closes.
     */
    fun retakeFromPhoto(uri: Uri, retakeId: String) {
        viewModelScope.launch {
            val page =
                try {
                    scanner.addPhoto(uri, context)
                } catch (e: Exception) {
                    messageChannel.send(Message(R.string.photo_unreadable))
                    return@launch
                }
            replacePage(retakeId, page)
            if (screen == Screen.Camera(retakeId)) back()
        }
    }

    /** The camera is done: Pages, if there are pages. */
    fun cameraDone() {
        if (pages.isEmpty()) back() else showPages()
    }

    /**
     * The camera is closed (its X or the back gesture): the page being retaken stays; else Pages,
     * if there are pages, as Done.
     */
    fun closeCamera(retakeId: String?) {
        if (retakeId != null || pages.isEmpty()) back() else cameraDone()
    }

    /** Home's "Continue scan": back to the pages of the document being made. */
    fun continueScan() {
        if (pages.isNotEmpty()) showPages()
    }

    /**
     * Pages, after the camera or an import: back to it if it is on the stack, else in place of the
     * camera and the import.
     */
    private fun showPages() {
        if (Screen.Pages in screens) {
            backTo(Screen.Pages)
        } else {
            screens.removeAll { it == Screen.Import || it is Screen.Camera }
            screens += Screen.Pages
        }
    }

    /**
     * A way in (spec/fast.md): a shortcut or the tile. Scan opens the camera, Import the photo
     * picker; an unfinished scan is kept and added to, an import going on is returned to.
     */
    fun wayIn(way: WayIn) {
        // Saved comes in a moment.
        if (saving) return
        if (screens.firstOrNull() == Screen.Welcome) {
            viewModelScope.launch { store.update { it.copy(welcomed = true) } }
        }
        saveSheet = false
        if (imports.isNotEmpty() && Screen.Import in screens) {
            backTo(Screen.Import)
        } else {
            if (pages.isEmpty()) documentLook = settings.value.look
            screens.clear()
            screens += WayIn.screens(way, unfinished = pages.isNotEmpty())
        }
        if (way == WayIn.IMPORT) pickChannel.trySend(Unit)
    }

    /** Pictures shared to the app: imported like photos (the welcome screen is skipped). */
    fun shared(uris: List<Uri>) {
        if (screens.lastOrNull() == Screen.Welcome) {
            viewModelScope.launch { store.update { it.copy(welcomed = true) } }
            screens.clear()
            screens += Screen.Home
        }
        importFiles(uris)
    }

    /**
     * Photos from the photo picker, or PDFs and pictures from Files or a share (spec/scanned.md):
     * their pages are found (or drawn, for a PDF) on the Import screen, one file after the other.
     */
    fun importFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (pages.isEmpty()) documentLook = settings.value.look
        val items = uris.map { ImportItem(UUID.randomUUID().toString(), null) }
        imports += items
        if (screen != Screen.Import) push(Screen.Import)
        viewModelScope.launch {
            for ((item, uri) in items.zip(uris)) {
                // Left out meanwhile (the import was cancelled).
                if (imports.none { it.id == item.id }) continue
                val pdf = runCatching { scanner.isPdf(uri, context) }.getOrDefault(false)
                if (pdf) importPdf(item, uri) else importPhoto(item, uri)
            }
        }
    }

    /** The photo [uri] of the import [item]. */
    private suspend fun importPhoto(item: ImportItem, uri: Uri) {
        val page =
            try {
                scanner.addPhoto(uri, context)
            } catch (e: Exception) {
                // A file that is not a picture (or is gone) is left out.
                dropImport(item.id, R.string.photo_unreadable)
                return
            }
        val index = imports.indexOfFirst { it.id == item.id }
        if (index >= 0) imports[index] = item.copy(page = page) else scanner.delete(page)
    }

    /**
     * The PDF [uri] of the import [item]: [item] becomes one item for each page taken, and each
     * gets its page as it is drawn. Stops when the import is left.
     */
    private suspend fun importPdf(item: ImportItem, uri: Uri) {
        var ids = emptyList<String>()
        try {
            scanner.addPdf(
                uri,
                context,
                taken = { count ->
                    val index = imports.indexOfFirst { it.id == item.id }
                    if (index < 0 || count.taken == 0) {
                        if (count.taken == 0) dropImport(item.id, R.string.pdf_unreadable)
                        return@addPdf false
                    }
                    val items =
                        List(count.taken) {
                            ImportItem(
                                if (it == 0) item.id else UUID.randomUUID().toString(),
                                null,
                                pdf = true,
                                origin = item.id,
                            )
                        }
                    imports.removeAt(index)
                    imports.addAll(index, items)
                    ids = items.map { it.id }
                    if (count.cut) say(R.string.pdf_cut)
                    true
                },
                added = { i, page ->
                    val index = imports.indexOfFirst { it.id == ids[i] }
                    if (index >= 0) {
                        imports[index] = imports[index].copy(page = page)
                        true
                    } else {
                        scanner.delete(page)
                        // Go on only while pages of this PDF are still in the import.
                        imports.any { it.origin == item.id }
                    }
                },
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            // The pages drawn so far stay; the others go.
            val locked = e is PdfImport.LockedException
            val left = imports.filter { it.origin == item.id && it.page == null }
            if (left.isEmpty() && ids.isNotEmpty()) return
            left.forEach { dropImport(it.id, null) }
            if (ids.isEmpty()) dropImport(item.id, null)
            say(if (locked) R.string.pdf_locked else R.string.pdf_unreadable)
        }
    }

    /** Leaves the item [id] out of the import, with the message [text]; none left: back. */
    private fun dropImport(id: String, text: Int?) {
        imports.removeAll { it.id == id }
        if (imports.isEmpty() && screen == Screen.Import) back()
        if (text != null) say(text)
    }

    /** Add the pages of the import to the document. */
    fun addImports() {
        pages += imports.mapNotNull { it.page }
        imports.clear()
        showPages()
    }

    /** Leaves the photo (or the page of a PDF) [id] out of the import. */
    fun removeImport(id: String) {
        val item = imports.firstOrNull { it.id == id } ?: return
        item.page?.let(scanner::delete)
        dropImport(id, null)
    }

    /** Leaves the import without its pages. */
    fun cancelImport() {
        imports.forEach { item -> item.page?.let(scanner::delete) }
        imports.clear()
        back()
    }

    /** The page [id] in the document or the import. */
    fun page(id: String): Page? =
        pages.firstOrNull { it.id == id }
            ?: imports.firstNotNullOfOrNull { it.page?.takeIf { p -> p.id == id } }

    fun updatePage(id: String, change: (Page) -> Page) {
        val index = pages.indexOfFirst { it.id == id }
        if (index >= 0) {
            pages[index] = change(pages[index])
            return
        }
        val importIndex = imports.indexOfFirst { it.page?.id == id }
        if (importIndex >= 0) {
            imports[importIndex] =
                imports[importIndex].copy(page = change(imports[importIndex].page!!))
        }
    }

    fun movePage(from: Int, to: Int) {
        if (from == to || from !in pages.indices || to !in pages.indices) return
        pages.add(to, pages.removeAt(from))
    }

    fun deletePage(id: String) {
        val index = pages.indexOfFirst { it.id == id }
        if (index < 0) return
        forgetUndo()
        undo = Undo.Delete(index, pages.removeAt(index))
        if (pages.isEmpty() && screen is Screen.OnePage) back()
        viewModelScope.launch { messageChannel.send(Message(R.string.page_deleted, undo = true)) }
    }

    /** Undo of the snackbar: the page deleted or split in two comes back. */
    fun undo() {
        when (val last = undo ?: return) {
            is Undo.Delete -> pages.add(last.index.coerceAtMost(pages.size), last.page)
            is Undo.Split -> {
                val index = pages.indexOfFirst { it.id == last.left }
                val right = pages.firstOrNull { it.id == last.right }
                // A half that was retaken or deleted since has lost the photo of the page.
                if (index < 0 || !last.page.source.exists()) return
                pages[index] = last.page
                right?.let {
                    pages.remove(it)
                    scanner.delete(it)
                }
            }
        }
        undo = null
    }

    /** Undo is no longer possible: a deleted page goes for good. */
    private fun forgetUndo() {
        (undo as? Undo.Delete)?.page?.let(scanner::delete)
        undo = null
    }

    /** Rotate: a quarter turn clockwise, of both parts of a page with a part under it. */
    fun rotatePage(id: String) {
        updatePage(id) { page ->
            page.copy(
                rotation = (page.rotation + 1) % 4,
                under = page.under?.let { it.copy(rotation = (it.rotation + 1) % 4) },
            )
        }
    }

    /**
     * Put the next page under this one (spec/pages.md): the page [id] and the one after it become
     * one page. Neither may have a part under it already.
     */
    fun putNextUnder(id: String) {
        val index = pages.indexOfFirst { it.id == id }
        val page = pages.getOrNull(index) ?: return
        val next = pages.getOrNull(index + 1) ?: return
        if (page.under != null || next.under != null) return
        pages[index] = page.copy(under = next.copy(look = null))
        pages.removeAt(index + 1)
    }

    /** Split of a page with a part under it: back into two pages, in the same place. */
    fun splitParts(id: String) {
        val index = pages.indexOfFirst { it.id == id }
        val page = pages.getOrNull(index) ?: return
        val under = page.under ?: return
        pages[index] = page.copy(under = null)
        pages.add(index + 1, under.copy(look = page.look))
    }

    /**
     * Split in two (spec/pages.md): the page becomes its left and its right half, each with its own
     * corners (the right half on a copy of the photo); Undo puts the page back.
     */
    fun splitInTwo(id: String) {
        val page = pages.firstOrNull { it.id == id } ?: return
        val quad = page.quad ?: return
        if (page.under != null) return
        viewModelScope.launch {
            val copy =
                try {
                    scanner.copyPhoto(page)
                } catch (e: Exception) {
                    messageChannel.send(Message(R.string.split_failed))
                    return@launch
                }
            // The page may have changed or gone meanwhile.
            val index = pages.indexOf(page)
            if (index < 0) {
                scanner.delete(copy)
                return@launch
            }
            val (left, right) = Sheet.halves(quad, page.rotation)
            forgetUndo()
            pages[index] = page.copy(quad = left)
            pages.add(
                index + 1,
                copy.copy(quad = right, rotation = page.rotation, look = page.look),
            )
            undo = Undo.Split(page, page.id, copy.id)
            messageChannel.send(Message(R.string.page_split, undo = true))
        }
    }

    /** Drops the document being made and its files. */
    fun discard() {
        clearDocument(pages.toList())
        screens.clear()
        screens += Screen.Home
    }

    /** Drops [done] (the pages saved or discarded); pages added meanwhile stay. */
    private fun clearDocument(done: List<Page>) {
        done.forEach(scanner::delete)
        forgetUndo()
        pages.removeAll(done.toSet())
        done.forEach {
            texts.remove(it.textKey)
            measures.remove(it.qualityKey)
            it.parts.forEach { part -> autoLooks.remove(part.autoKey) }
        }
        saveSheet = false
        typedName = null
        sharing = null
        protect = false
        password = ""
        passwordAgain = ""
    }

    // The text and the name.

    /** Reads the text of each page that has none, one at a time, as pages come and change. */
    private suspend fun readTexts() {
        snapshotFlow { pages.toList() to settings.value.languages }
            .collect { (list, languages) ->
                for (page in list) {
                    if (page.textKey in texts) continue
                    val lines =
                        try {
                            scanner.readText(page, languages)
                        } catch (e: Exception) {
                            // No text is better than no PDF: the page is saved without a text
                            // layer.
                            emptyList()
                        }
                    texts[page.textKey] = lines
                }
            }
    }

    /** Looks at each page with corners once (spec/quality.md), as pages come and change. */
    private suspend fun measurePages() {
        snapshotFlow { pages.toList() }
            .collect { list ->
                for (page in list) {
                    if (page.quad == null || page.qualityKey in measures) continue
                    val measure =
                        try {
                            scanner.measure(page)
                        } catch (e: Exception) {
                            // Without a look the page is just not marked.
                            null
                        } ?: continue
                    measures[page.qualityKey] = measure
                }
            }
    }

    /** Picks the look of each page in Auto once (spec/looks.md), as pages and looks change. */
    private suspend fun pickAutoLooks() {
        snapshotFlow { pages.filter { it.lookIn(documentLook) == Look.AUTO } }
            .collect { list ->
                // A page with a part under it: each part by itself (spec/pages.md).
                for (page in list.flatMap { it.parts }) {
                    if (page.quad == null || page.autoKey in autoLooks) continue
                    autoLooks[page.autoKey] =
                        try {
                            scanner.autoLook(page)
                        } catch (e: Exception) {
                            // A page that cannot be looked at keeps its colours.
                            Look.COLOUR
                        }
                }
            }
    }

    /** The look of [page] as it is made (Auto picked); null while Auto still looks at it. */
    fun lookOf(page: Page): Look? =
        when (val look = page.lookIn(documentLook)) {
            Look.AUTO -> {
                // A page with a part under it: from the looks of both (spec/pages.md).
                val looks =
                    page.parts.map {
                        if (it.quad == null) Look.COLOUR else autoLooks[it.autoKey] ?: return null
                    }
                if (looks.size == 1) looks[0] else Sheet.look(looks)
            }
            else -> look
        }

    /**
     * The mark of the page at [index] (spec/quality.md), or null. A page with a part under it is
     * not marked, nor compared with.
     */
    fun mark(index: Int): PageQuality.Mark? {
        val page =
            pages.getOrNull(index)?.takeIf { it.quad != null && it.under == null } ?: return null
        val before = pages.getOrNull(index - 1)?.takeIf { it.quad != null && it.under == null }
        return PageQuality.mark(
            measures[page.qualityKey],
            before?.let { measures[it.qualityKey] },
            index,
            // A page of a PDF is never blurry (spec/scanned.md).
            photographed = !page.pdf,
        )
    }

    /** The day of the scan in the phone's time zone. */
    val today: LocalDate
        get() = LocalDate.now(clock)

    /** The suggested name (spec/names.md); null while the text of the first page is being read. */
    val suggestedName: String?
        get() {
            val first = pages.firstOrNull() ?: return DocumentName.suggest(today, null)
            if (!settings.value.nameFromText) return DocumentName.suggest(today, null)
            val lines = texts[first.textKey] ?: return null
            // The name comes from the first part of a page with a part under it (spec/pages.md).
            val named =
                if (first.under == null) lines else lines.filter { it.top + it.height / 2 < 0.5f }
            return DocumentName.suggest(today, named)
        }

    // Saving.

    /** The places of the sheet: the phone, each WebDAV place, Share. */
    fun targets(settings: Settings): List<Target> =
        listOf(Target.Phone) + settings.places.map { Target.WebDavPlace(it) } + Target.Share

    fun lastTarget(settings: Settings): Target =
        when (val last = settings.lastPlace) {
            null,
            Settings.PHONE -> Target.Phone
            else -> settings.place(last)?.let { Target.WebDavPlace(it) } ?: Target.Phone
        }

    /** True if saving to the phone needs a folder to be picked first. */
    fun needsPhoneFolder(settings: Settings = this.settings.value): Boolean {
        val folder = settings.phoneFolder ?: return true
        return !demo && !PhoneFolder.usable(context, folder)
    }

    fun setPhoneFolder(tree: Uri) {
        val name = PhoneFolder.keep(context, tree)
        viewModelScope.launch {
            store.update { it.copy(phoneFolder = tree.toString(), phoneFolderName = name) }
        }
    }

    /** Where Pages saves at once (spec/fast.md, Save without asking), or null: Name & save. */
    fun fastTarget(settings: Settings = this.settings.value): Target? =
        FastSave.target(settings, phoneFolderUsable = !needsPhoneFolder(settings))

    /** The primary button of Pages: saves at once (Save without asking), else Name & save. */
    fun saveOrAsk() {
        val target = fastTarget()
        if (target == null) saveSheet = true else save(typedName, target)
    }

    /**
     * Saves the document as [typedName], or (null) as the suggested name once the text is read;
     * with a [password], the PDF is encrypted (spec/pdf.md).
     */
    fun save(typedName: String?, target: Target, password: String? = null) {
        if (saving || pages.isEmpty() || demo) return
        saving = true
        val document = pages.toList()
        val pdf = File(context.cacheDir, "$PDFS/${UUID.randomUUID()}.pdf")
        viewModelScope.launch {
            try {
                // The PDF has the text of every page, so it waits for the text still being read.
                // And for the look Auto picks for each page.
                snapshotFlow { document.all { it.textKey in texts && lookOf(it) != null } }
                    .first { it }
                val looks = document.map { lookOf(it) ?: Look.COLOUR }
                val name =
                    DocumentName.clean(typedName ?: suggestedName.orEmpty()).ifEmpty {
                        DocumentName.suggest(today, null)
                    }
                withContext(Dispatchers.IO) {
                    pdf.parentFile!!.mkdirs()
                    pdf.outputStream().use { out ->
                        scanner.writePdf(
                            document,
                            looks,
                            settings.value.fileSize,
                            texts.toMap(),
                            PdfInfo(name, BuildConfig.VERSION_NAME, ZonedDateTime.now(clock)),
                            out,
                            scanned = settings.value.lookScanned,
                            password = password,
                        )
                    }
                }
                val searchable = document.any { texts[it.textKey].orEmpty().isNotEmpty() }
                val result =
                    withContext(Dispatchers.IO) { deliver(pdf, name, document.size, target) }
                        .copy(searchable = searchable)
                if (target == Target.Share) {
                    // Done only when an app is picked: a closed share sheet keeps the pages.
                    sharing = document to result
                    saveSheet = false
                    return@launch
                }
                val placeId = (target as? Target.WebDavPlace)?.place?.id ?: Settings.PHONE
                store.update { it.copy(lastPlace = placeId) }
                finishSave(document, result)
            } catch (e: Exception) {
                pdf.delete()
                messageChannel.send(Message(R.string.save_failed))
            } finally {
                saving = false
            }
        }
    }

    /** The document is saved (or shared): its pages go, and Saved shows where. */
    private fun finishSave(document: List<Page>, result: SavedResult) {
        clearDocument(document)
        saved = result
        screens.clear()
        screens += Screen.Home
        screens += Screen.Saved
    }

    private suspend fun deliver(pdf: File, name: String, pages: Int, target: Target): SavedResult {
        val bytes = pdf.length()
        val now = clock.millis()
        val id = UUID.randomUUID().toString()
        return when (target) {
            Target.Phone -> {
                val folder = settings.value.phoneFolder!!
                val document = PhoneFolder.save(context, folder, name, pdf)
                pdf.delete()
                val placeName = context.getString(R.string.place_phone)
                remember(
                    Recent(
                        id,
                        document.name ?: "$name.pdf",
                        pages,
                        Settings.PHONE,
                        placeName,
                        Recent.State.DONE,
                        now,
                        document.uri.toString(),
                    )
                )
                SavedResult(
                    document.name ?: "$name.pdf",
                    pages,
                    bytes,
                    "$placeName › ${settings.value.phoneFolderName}",
                    waiting = false,
                    placeName = placeName,
                    uri = document.uri.toString(),
                )
            }
            is Target.WebDavPlace -> {
                val queued = Uploads.file(context, id)
                queued.parentFile!!.mkdirs()
                if (!pdf.renameTo(queued)) {
                    pdf.copyTo(queued, overwrite = true)
                    pdf.delete()
                }
                remember(
                    Recent(
                        id,
                        "$name.pdf",
                        pages,
                        target.place.id,
                        target.place.name,
                        Recent.State.WAITING,
                        now,
                    )
                )
                Uploads.enqueue(context, id)
                SavedResult(
                    "$name.pdf",
                    pages,
                    bytes,
                    target.place.where,
                    waiting = true,
                    placeName = target.place.name,
                    uri = null,
                    entryId = id,
                )
            }
            Target.Share -> {
                val folder = Share.folder(context)
                folder.deleteRecursively()
                folder.mkdirs()
                val shared = File(folder, "$name.pdf")
                pdf.renameTo(shared)
                intentChannel.send(Share.intent(context, listOf(shared), tellChosen = true))
                SavedResult(
                    "$name.pdf",
                    pages,
                    bytes,
                    null,
                    waiting = false,
                    placeName = "",
                    uri = null,
                )
            }
        }
    }

    /**
     * Adds [entry] to "Recently saved": the newest 20, and older scans that still wait, because the
     * upload queue follows them there.
     */
    private suspend fun remember(entry: Recent) {
        store.update { s ->
            val recent = listOf(entry) + s.recent
            s.copy(
                recent =
                    recent.filterIndexed { i, it ->
                        i < Settings.MAX_RECENT || it.state != Recent.State.DONE
                    }
            )
        }
    }

    // Home.

    /** A tap on a document of "Recently saved". */
    fun openRecent(entry: Recent) {
        val uri = entry.uri
        if (uri != null) {
            val view =
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri.toUri(), "application/pdf")
                    .addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
                    )
            viewModelScope.launch { intentChannel.send(view) }
            return
        }
        val place = settings.value.place(entry.placeId)
        when (entry.state) {
            Recent.State.DONE -> say(R.string.saved_to_place, place?.where ?: entry.placeName)
            // A tap is a try now.
            Recent.State.WAITING -> {
                retryUploads(setOf(entry.id))
                say(R.string.trying_now, entry.placeName)
            }
            Recent.State.FAILED -> fixUpload(entry)
        }
    }

    /**
     * A stopped upload: a refused password or a folder that could not be made is fixed in the
     * place; a full or refusing server is tried again.
     */
    fun fixUpload(entry: Recent) {
        val place = settings.value.place(entry.placeId)
        when {
            place != null &&
                (entry.problem == null ||
                    entry.problem == Recent.Problem.AUTH ||
                    entry.problem == Recent.Problem.FOLDER) -> push(Screen.EditPlace(place.id))
            else -> {
                retryUploads(setOf(entry.id))
                say(R.string.trying_now, entry.placeName)
            }
        }
    }

    fun say(text: Int, arg: String? = null) {
        viewModelScope.launch { messageChannel.send(Message(text, arg)) }
    }

    /** Tries the uploads that wait now: all, or those of [ids]. */
    fun retryUploads(ids: Set<String>? = null) {
        if (demo) return
        viewModelScope.launch { Uploads.retryAll(context, store, ids) }
    }

    // Settings and places.

    fun updateSettings(change: (Settings) -> Settings) {
        viewModelScope.launch { store.update(change) }
    }

    /**
     * Checks a place and keeps it (spec/places.md, "Check and add"). An empty [password] for a
     * place that exists keeps its password.
     */
    suspend fun checkAndKeep(
        id: String?,
        kind: PlaceKind,
        name: String,
        typedAddress: String,
        user: String,
        password: String,
        folder: String,
        allowHttp: Boolean,
    ): PlaceCheck {
        val address =
            when (val a = WebDavUrls.address(typedAddress, allowHttp)) {
                is Address.Ok -> a.url
                is Address.AskForHttp -> return PlaceCheck.ASK_HTTP
                Address.HttpRefused -> return PlaceCheck.HTTP_REFUSED
                Address.Invalid -> return PlaceCheck.ADDRESS
            }
        val old = id?.let { settings.value.place(it) }
        val secret =
            if (password.isEmpty() && old != null) {
                withContext(Dispatchers.IO) { runCatching { Secrets.decrypt(old.secret) } }
                    .getOrNull() ?: return PlaceCheck.AUTH
            } else {
                password
            }
        val result =
            withContext(Dispatchers.IO) {
                WebDav()
                    .check(WebDavUrls.root(kind, address, user.trim()), folder, user.trim(), secret)
            }
        if (result != CheckResult.OK) {
            return when (result) {
                CheckResult.AUTH -> PlaceCheck.AUTH
                CheckResult.NO_ANSWER -> PlaceCheck.NO_ANSWER
                CheckResult.MOVED -> PlaceCheck.MOVED
                else -> PlaceCheck.FOLDER
            }
        }
        val sealed = withContext(Dispatchers.IO) { Secrets.encrypt(secret) }
        val place =
            Place(
                id = id ?: UUID.randomUUID().toString(),
                kind = kind,
                name = name.trim().ifEmpty { address.host },
                address = address.toString().trimEnd('/'),
                user = user.trim(),
                folder = WebDavUrls.folderSegments(folder).joinToString("/"),
                secret = sealed,
            )
        store.update { s ->
            val places =
                if (old == null) s.places + place
                else s.places.map { if (it.id == place.id) place else it }
            // A new password may be the fix for uploads the server did not accept.
            s.copy(places = places)
        }
        if (old != null)
            Uploads.retryAll(context, store, waitingFor(place.id).map { it.id }.toSet())
        messageChannel.send(Message(R.string.place_connected, place.where))
        return PlaceCheck.OK
    }

    /** The scans that wait for [placeId]. */
    fun waitingFor(placeId: String): List<Recent> =
        settings.value.recent.filter { it.placeId == placeId && it.state != Recent.State.DONE }

    /** Deletes a place; [shareWaiting] shares its waiting scans first. */
    fun deletePlace(placeId: String, shareWaiting: Boolean) {
        val waiting = waitingFor(placeId)
        viewModelScope.launch {
            if (shareWaiting && waiting.isNotEmpty()) {
                val files =
                    withContext(Dispatchers.IO) {
                        val folder = Share.folder(context)
                        folder.deleteRecursively()
                        folder.mkdirs()
                        waiting.mapNotNull { entry ->
                            Uploads.file(context, entry.id)
                                .takeIf { it.exists() }
                                ?.copyTo(File(folder, entry.name), overwrite = true)
                        }
                    }
                if (files.isNotEmpty()) intentChannel.send(Share.intent(context, files))
            }
            Uploads.cancel(context, waiting.map { it.id })
            store.update { s ->
                s.copy(
                    places = s.places.filterNot { it.id == placeId },
                    recent =
                        s.recent.filterNot {
                            it.placeId == placeId && it.state != Recent.State.DONE
                        },
                    lastPlace = s.lastPlace.takeIf { it != placeId },
                )
            }
            back()
        }
    }

    private companion object {
        const val SCREENS = "screens"
        const val SHEET = "sheet"
        const val NAME = "name"

        /** The folder in the cache of the PDFs being written. */
        const val PDFS = "pdf"
    }
}
