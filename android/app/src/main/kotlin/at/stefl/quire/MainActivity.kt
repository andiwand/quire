package at.stefl.quire

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import at.stefl.quire.store.Recent
import at.stefl.quire.ui.CameraScreen
import at.stefl.quire.ui.CornersScreen
import at.stefl.quire.ui.EditPlaceScreen
import at.stefl.quire.ui.HomeScreen
import at.stefl.quire.ui.ImportScreen
import at.stefl.quire.ui.OnePageScreen
import at.stefl.quire.ui.PagesScreen
import at.stefl.quire.ui.QuireTheme
import at.stefl.quire.ui.SaveSheet
import at.stefl.quire.ui.SavedScreen
import at.stefl.quire.ui.SettingsScreen
import at.stefl.quire.ui.WelcomeScreen
import java.time.LocalTime

class MainActivity : ComponentActivity() {
    private val scene: ScreenshotScene? by lazy { ScreenshotMode.scene(intent) }

    private val model: QuireModel by viewModels {
        viewModelFactory { initializer { QuireModel(application, scene) } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleShare(intent)
        setContent { QuireRoot(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** Pictures shared to the app are imported like photos from the picker. */
    private fun handleShare(intent: Intent?) {
        if (intent == null || model.demo) return
        val uris =
            when (intent.action) {
                Intent.ACTION_SEND -> listOfNotNull(intent.streamExtra())
                Intent.ACTION_SEND_MULTIPLE -> intent.streamExtras()
                else -> return
            }
        // Only content URIs: a file URI could point into the app's own storage.
        model.shared(uris.filter { it.scheme == ContentResolver.SCHEME_CONTENT })
    }

    private fun Intent.streamExtra(): Uri? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION") getParcelableExtra(Intent.EXTRA_STREAM)

    private fun Intent.streamExtras(): List<Uri> =
        if (Build.VERSION.SDK_INT >= 33)
            getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else
            @Suppress("DEPRECATION") getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
}

/** Where the folder picker opens: Documents (spec/places.md suggests "Documents/Open Scanner"). */
private val DOCUMENTS =
    DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")

/** The app: the screen on top of the stack, the sheets and the messages. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuireRoot(model: QuireModel) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val settings by model.settings.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var askDiscard by remember { mutableStateOf(false) }
    // A save to the phone waits for the folder to be picked.
    var pendingSave by remember { mutableStateOf<Pair<String, Target>?>(null) }

    val pickPhotos =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris
            ->
            model.importPhotos(uris)
        }
    fun pickPhotos() =
        pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    val pickFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            if (tree != null) model.setPhoneFolder(tree)
            pendingSave?.let { (name, target) -> if (tree != null) model.save(name, target) }
            pendingSave = null
        }

    fun start(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            model.say(R.string.no_app)
        }
    }

    LaunchedEffect(model) { model.intents.collect { start(it) } }
    LaunchedEffect(model) {
        model.messages.collect { message ->
            val text =
                if (message.arg != null) resources.getString(message.text, message.arg)
                else resources.getString(message.text)
            val result =
                snackbar.showSnackbar(
                    text,
                    actionLabel = if (message.undo) resources.getString(R.string.undo) else null,
                    duration = SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) model.undoDelete()
        }
    }

    val screen = model.screen
    // The camera and the page editor are always dark; the rest follows the system.
    val dark =
        screen is Screen.Camera ||
            screen is Screen.Corners ||
            screen is Screen.OnePage ||
            isSystemInDarkTheme()
    val view = LocalView.current
    SideEffect {
        val window = (view.context as Activity).window
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    QuireTheme(dark = dark) {
        BackHandler(enabled = model.screens.size > 1 || screen == Screen.Pages) {
            when (screen) {
                Screen.Pages -> askDiscard = true
                Screen.Import -> model.cancelImport()
                else -> model.back()
            }
        }
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                screen,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "screen",
            ) { shown ->
                Screen(
                    model,
                    shown,
                    settings,
                    askDiscard,
                    { askDiscard = it },
                    ::pickPhotos,
                    { pickFolder.launch(DOCUMENTS) },
                    ::start,
                )
            }
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 96.dp),
            )
        }
        if (model.saveSheet && screen == Screen.Pages) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            SaveSheet(
                sheetState = sheetState,
                settings = settings,
                suggestedName = model.suggestedName,
                dateOnlyName = at.stefl.quire.DocumentName.suggest(model.today, null),
                targets = model.targets(settings),
                initialTarget = model.lastTarget(settings),
                pageCount = model.pages.size,
                saving = model.saving,
                onDismiss = { model.saveSheet = false },
                onSave = { name, target ->
                    if (target == Target.Phone && model.needsPhoneFolder()) {
                        pendingSave = name to target
                        pickFolder.launch(DOCUMENTS)
                    } else {
                        model.save(name, target)
                    }
                },
            )
        }
    }
}

@Composable
private fun Screen(
    model: QuireModel,
    screen: Screen,
    settings: at.stefl.quire.store.Settings,
    askDiscard: Boolean,
    onAskDiscard: (Boolean) -> Unit,
    pickPhotos: () -> Unit,
    pickFolder: () -> Unit,
    start: (Intent) -> Unit,
) {
    val resources = LocalResources.current
    when (screen) {
        Screen.Welcome -> WelcomeScreen(onStart = model::finishWelcome)
        Screen.Home ->
            HomeScreen(
                settings = settings,
                time = LocalTime.now(model.clock),
                onScan = model::scan,
                onImport = pickPhotos,
                onSettings = { model.push(Screen.Settings) },
                onRetry = model::retryUploads,
                onOpen = model::openRecent,
            )
        is Screen.Camera ->
            CameraScreen(
                scanner = model.scanner,
                pages = model.pages,
                documentLook = model.documentLook,
                autoShot = settings.autoShot,
                retake = screen.retakeId != null,
                onPhoto = { model.captured(it, screen.retakeId) },
                onDone = { if (screen.retakeId != null) model.back() else model.cameraDone() },
                onClose = {
                    if (screen.retakeId != null || model.pages.isEmpty()) model.back()
                    else model.cameraDone()
                },
                onPhotos = pickPhotos,
            )
        Screen.Import ->
            ImportScreen(
                scanner = model.scanner,
                items = model.imports,
                onBack = model::cancelImport,
                onMore = pickPhotos,
                onCorners = { model.push(Screen.Corners(it)) },
                onAdd = model::addImports,
            )
        is Screen.Corners -> {
            val page = model.page(screen.pageId)
            if (page == null) {
                LaunchedEffect(Unit) { model.back() }
            } else {
                CornersScreen(
                    scanner = model.scanner,
                    page = page,
                    onCancel = model::back,
                    onDone = { quad ->
                        model.updatePage(page.id) { it.copy(quad = quad, found = quad != null) }
                        model.back()
                    },
                    onNoPage = { model.say(R.string.no_page_found) },
                )
            }
        }
        Screen.Pages ->
            PagesScreen(
                scanner = model.scanner,
                pages = model.pages,
                look = model.documentLook,
                textRead = model.textRead,
                onLook = { model.documentLook = it },
                onOpen = { model.push(Screen.OnePage(it.id)) },
                onMove = model::movePage,
                onScanMore = { model.push(Screen.Camera()) },
                onFromPhotos = pickPhotos,
                onSave = { model.saveSheet = true },
                onDiscard = {
                    onAskDiscard(false)
                    model.discard()
                },
                askDiscard = askDiscard,
                onAskDiscard = onAskDiscard,
            )
        is Screen.OnePage ->
            OnePageScreen(
                scanner = model.scanner,
                pages = model.pages,
                pageId = screen.pageId,
                documentLook = model.documentLook,
                onBack = model::back,
                onShown = { model.screens[model.screens.lastIndex] = Screen.OnePage(it) },
                onRotate = { page ->
                    model.updatePage(page.id) { it.copy(rotation = (it.rotation + 1) % 4) }
                },
                onCorners = { model.push(Screen.Corners(it.id)) },
                onLook = { page, look -> model.updatePage(page.id) { it.copy(look = look) } },
                onRetake = { model.push(Screen.Camera(retakeId = it.id)) },
                onDelete = { model.deletePage(it.id) },
            )
        Screen.Saved -> {
            val result = model.saved
            if (result == null) {
                LaunchedEffect(Unit) { model.back() }
            } else {
                val uploaded =
                    settings.recent.firstOrNull { it.id == result.entryId }?.state ==
                        Recent.State.DONE
                SavedScreen(
                    result = result,
                    uploaded = uploaded,
                    onOpen = {
                        settings.recent.firstOrNull { it.uri == result.uri }?.let(model::openRecent)
                    },
                    onScanAnother = {
                        model.back()
                        model.scan()
                    },
                    onDone = model::back,
                )
            }
        }
        Screen.Settings ->
            SettingsScreen(
                settings = settings,
                onBack = model::back,
                onPhoneFolder = pickFolder,
                onPlace = { model.push(Screen.EditPlace(it)) },
                onChange = model::updateSettings,
                onLink = { start(Intent(Intent.ACTION_VIEW, resources.getString(it).toUri())) },
            )
        is Screen.EditPlace -> {
            val place = screen.placeId?.let { settings.place(it) }
            EditPlaceScreen(
                place = place,
                waiting = place?.let { model.waitingFor(it.id).size } ?: 0,
                onCancel = model::back,
                onCheck = { form, allowHttp ->
                    model.checkAndKeep(
                        place?.id,
                        form.kind,
                        form.name,
                        form.address,
                        form.user,
                        form.password,
                        form.folder,
                        allowHttp,
                    )
                },
                onDelete = { share -> place?.let { model.deletePlace(it.id, share) } },
            )
        }
    }
}
