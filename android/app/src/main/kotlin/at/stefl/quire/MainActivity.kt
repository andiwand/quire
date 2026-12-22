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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import at.stefl.quire.store.Recent
import at.stefl.quire.ui.CameraScreen
import at.stefl.quire.ui.CornersScreen
import at.stefl.quire.ui.EditPlaceScreen
import at.stefl.quire.ui.HomeScreen
import at.stefl.quire.ui.ImportScreen
import at.stefl.quire.ui.MAX_WIDTH
import at.stefl.quire.ui.OnePageScreen
import at.stefl.quire.ui.PagesScreen
import at.stefl.quire.ui.QuireTheme
import at.stefl.quire.ui.SaveSheet
import at.stefl.quire.ui.SavedScreen
import at.stefl.quire.ui.SettingsScreen
import at.stefl.quire.ui.TEAL_DARK
import at.stefl.quire.ui.WelcomeScreen
import at.stefl.quire.ui.colors
import java.time.LocalTime

class MainActivity : ComponentActivity() {
    private val scene: ScreenshotScene? by lazy { ScreenshotMode.scene(intent) }

    private val model: QuireModel by viewModels {
        viewModelFactory {
            initializer { QuireModel(application, scene, createSavedStateHandle()) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        setContent { QuireRoot(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /**
     * A way in (a shortcut, the tile) opens the camera or the photo picker; pictures and PDFs
     * shared to the app are imported like files from Files.
     */
    private fun handleIntent(intent: Intent?) {
        if (intent == null || model.demo) return
        // Opened again from Recents: the shortcut or the share was handled already.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        WayIn.of(intent.action)?.let {
            model.wayIn(it)
            return
        }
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
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    // A save to the phone waits for the folder to be picked: first a word on what comes, then the
    // picker. The name to save is kept until then.
    var askFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSave by rememberSaveable { mutableStateOf<String?>(null) }
    // A save waiting for the folder was protected: if Android closed the app meanwhile, the
    // password is gone, and the sheet asks again instead of saving without it.
    var pendingProtected by rememberSaveable { mutableStateOf(false) }
    // The page that a photo picked in the camera replaces.
    var retakeFor by rememberSaveable { mutableStateOf<String?>(null) }

    val pickPhotos =
        rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris
            ->
            model.importFiles(uris)
        }
    fun pickPhotos() =
        pickPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    // Files: PDFs and pictures (spec/scanned.md).
    val pickFiles =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            model.importFiles(uris)
        }
    fun pickFiles() = pickFiles.launch(arrayOf("application/pdf", "image/*"))
    val pickOne =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val id = retakeFor
            if (uri != null && id != null) model.retakeFromPhoto(uri, id)
            retakeFor = null
        }
    val pickFolder =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            if (tree != null) model.setPhoneFolder(tree)
            pendingSave?.let { name ->
                when {
                    tree == null -> model.say(R.string.no_folder_picked)
                    pendingProtected && model.chosenPassword == null -> model.saveSheet = true
                    else -> model.save(name, Target.Phone, model.chosenPassword)
                }
            }
            pendingSave = null
            pendingProtected = false
        }

    fun start(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            model.say(R.string.no_app)
        }
    }

    LaunchedEffect(model) { model.intents.collect { start(it) } }
    LaunchedEffect(model) { model.photoPicks.collect { pickPhotos() } }
    LaunchedEffect(model) {
        model.messages.collect { message ->
            val text =
                if (message.arg != null) resources.getString(message.text, message.arg)
                else resources.getString(message.text)
            val result =
                snackbar.showSnackbar(
                    text,
                    actionLabel = if (message.undo) resources.getString(R.string.undo) else null,
                    // Long enough to find Undo.
                    duration = if (message.undo) SnackbarDuration.Long else SnackbarDuration.Short,
                )
            if (result == SnackbarResult.ActionPerformed) model.undo()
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
                // As the X of the camera: the pages taken are not left behind.
                is Screen.Camera -> model.closeCamera(screen.retakeId)
                else -> model.back()
            }
        }
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                screen,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "screen",
                // A swipe to another page of One page is the same screen, not a fade to a new one.
                contentKey = { if (it is Screen.OnePage) Screen.OnePage::class else it },
            ) { shown ->
                Screen(
                    model,
                    shown,
                    settings,
                    askDiscard,
                    { askDiscard = it },
                    ::pickPhotos,
                    ::pickFiles,
                    { id ->
                        retakeFor = id
                        pickOne.launch(
                            PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly
                            )
                        )
                    },
                    { pickFolder.launch(DOCUMENTS) },
                    ::start,
                )
            }
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(bottom = 96.dp)
                    .widthIn(max = MAX_WIDTH),
            ) { data ->
                // The design's snackbar: dark, white text, a teal Undo.
                Snackbar(
                    data,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colors.snackbar,
                    contentColor = Color.White,
                    actionColor = TEAL_DARK,
                )
            }
        }
        if (model.saveSheet && screen == Screen.Pages) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            SaveSheet(
                sheetState = sheetState,
                settings = settings,
                suggestedName = model.suggestedName,
                typedName = model.typedName,
                onName = { model.typedName = it },
                dateOnlyName = at.stefl.quire.DocumentName.suggest(model.today, null),
                targets = model.targets(settings),
                initialTarget = model.lastTarget(settings),
                pageCount = model.pages.size,
                saving = model.saving,
                onLookScanned = { on -> model.updateSettings { it.copy(lookScanned = on) } },
                protect = model.protect,
                onProtect = { on ->
                    model.protect = on
                    if (!on) {
                        model.password = ""
                        model.passwordAgain = ""
                    }
                },
                password = model.password,
                onPassword = { model.password = it },
                passwordAgain = model.passwordAgain,
                onPasswordAgain = { model.passwordAgain = it },
                onDismiss = { model.saveSheet = false },
                onSave = { name, target ->
                    if (target == Target.Phone && model.needsPhoneFolder()) {
                        askFolder = name
                    } else {
                        model.save(name, target, model.chosenPassword)
                    }
                },
            )
        }
        askFolder?.let { name ->
            AlertDialog(
                onDismissRequest = { askFolder = null },
                title = { Text(stringResource(R.string.pick_folder_title)) },
                text = { Text(stringResource(R.string.pick_folder_text)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            askFolder = null
                            pendingSave = name
                            pendingProtected = model.protect
                            pickFolder.launch(DOCUMENTS)
                        }
                    ) {
                        Text(stringResource(R.string.pick_folder_go), color = colors.tealText)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { askFolder = null }) {
                        Text(stringResource(R.string.cancel), color = colors.tealText)
                    }
                },
                containerColor = colors.card,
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
    pickFiles: () -> Unit,
    pickPhotoFor: (String) -> Unit,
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
                now = model.clock.millis(),
                draftPages = model.pages.size,
                onContinue = model::continueScan,
                onScan = model::scan,
                onImport = pickPhotos,
                onImportFiles = pickFiles,
                onSettings = { model.push(Screen.Settings) },
                onRetry = { model.retryUploads() },
                onFix = model::fixUpload,
                onOpen = model::openRecent,
            )
        is Screen.Camera ->
            CameraScreen(
                scanner = model.scanner,
                pages = model.pages,
                lookOf = model::lookOf,
                autoShot = settings.autoShot,
                retake = screen.retakeId != null,
                onPhoto = { model.captured(it, screen.retakeId) },
                onDone = { if (screen.retakeId != null) model.back() else model.cameraDone() },
                onClose = { model.closeCamera(screen.retakeId) },
                // A photo picked while retaking replaces the page, as a shot would.
                onPhotos = { screen.retakeId?.let(pickPhotoFor) ?: pickPhotos() },
            )
        Screen.Import ->
            ImportScreen(
                scanner = model.scanner,
                items = model.imports,
                onBack = model::cancelImport,
                onMore = pickPhotos,
                onMoreFiles = pickFiles,
                onCorners = { model.push(Screen.Corners(it)) },
                onRemove = model::removeImport,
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
                lookOf = model::lookOf,
                textRead = model.textRead,
                mark = model::mark,
                onLook = { model.documentLook = it },
                onOpen = { model.push(Screen.OnePage(it.id)) },
                onMove = model::movePage,
                onScanMore = { model.push(Screen.Camera()) },
                onFromPhotos = pickPhotos,
                fastPlace =
                    remember(settings) { model.fastTarget(settings) }
                        ?.let {
                            when (it) {
                                is Target.WebDavPlace -> it.place.name
                                else -> stringResource(R.string.place_phone)
                            }
                        },
                saving = model.saving,
                onSave = model::saveOrAsk,
                onChange = { model.saveSheet = true },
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
                lookOf = model::lookOf,
                mark = model::mark,
                onBack = model::back,
                onShown = { model.screens[model.screens.lastIndex] = Screen.OnePage(it) },
                onRotate = { model.rotatePage(it.id) },
                onCorners = { model.push(Screen.Corners(it.id)) },
                onPutNextUnder = { model.putNextUnder(it.id) },
                onSplitParts = { model.splitParts(it.id) },
                onSplitInTwo = { model.splitInTwo(it.id) },
                onLook = { page, look -> model.updatePage(page.id) { it.copy(look = look) } },
                onRetake = { model.push(Screen.Camera(retakeId = it.id)) },
                onDelete = { model.deletePage(it.id) },
                onDiscard = model::discard,
            )
        Screen.Saved -> {
            val result = model.saved
            if (result == null) {
                LaunchedEffect(Unit) { model.back() }
            } else {
                val entry = settings.recent.firstOrNull { it.id == result.entryId }
                SavedScreen(
                    result = result,
                    uploaded = entry?.state == Recent.State.DONE,
                    // The first try was refused (spec/flow.md, Saved).
                    refused =
                        entry?.state == Recent.State.FAILED && entry.problem == Recent.Problem.AUTH,
                    onChangePassword = { entry?.let(model::fixUpload) },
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
                onMessage = { model.say(it) },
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
