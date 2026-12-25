package com.mnaggarse.kotoby

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mnaggarse.kotoby.core.database.repository.LibraryRepository
import com.mnaggarse.kotoby.core.datastore.SettingsRepository
import com.mnaggarse.kotoby.core.designsystem.theme.KotobyTheme
import com.mnaggarse.kotoby.core.model.AppSettings
import com.mnaggarse.kotoby.core.readerengine.PdfEngineManager
import com.mnaggarse.kotoby.feature.library.CollectionScreen
import com.mnaggarse.kotoby.feature.library.LibraryScreen
import com.mnaggarse.kotoby.feature.reader.ReaderScreen
import com.mnaggarse.kotoby.feature.settings.SettingsScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
data object LibraryRoute

@Serializable
data class ReaderRoute(val bookId: Long)

@Serializable
data class CollectionRoute(val collectionId: Long)

@Serializable
data object SettingsRoute

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var libraryRepository: LibraryRepository
    @Inject lateinit var pdfEngineManager: PdfEngineManager

    private val pendingOpenBookId = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleIncomingPdfIntent(intent)
        }

        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val openBookId by pendingOpenBookId.collectAsStateWithLifecycle()

            KotobyTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                palettePreset = settings.palettePreset,
            ) {
                val navController = rememberNavController()

                val safePopBack: () -> Unit = {
                    if (navController.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
                        navController.popBackStack()
                    }
                }

                LaunchedEffect(openBookId) {
                    val id = openBookId ?: return@LaunchedEffect
                    pendingOpenBookId.value = null
                    if (id > 0L) {
                        navController.navigate(ReaderRoute(id)) { launchSingleTop = true }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = LibraryRoute,
                ) {
                    composable<LibraryRoute> {
                        LibraryScreen(
                            onOpenBook = { bookId ->
                                if (bookId > 0L) {
                                    navController.navigate(ReaderRoute(bookId)) { launchSingleTop = true }
                                }
                            },
                            onOpenCollection = { colId ->
                                if (colId > 0L) {
                                    navController.navigate(CollectionRoute(colId)) { launchSingleTop = true }
                                }
                            },
                            onOpenSettings = {
                                navController.navigate(SettingsRoute) { launchSingleTop = true }
                            },
                        )
                    }
                    composable<CollectionRoute> {
                        CollectionScreen(
                            onBack = safePopBack,
                            onOpenBook = { bookId ->
                                if (bookId > 0L) {
                                    navController.navigate(ReaderRoute(bookId)) { launchSingleTop = true }
                                }
                            },
                        )
                    }
                    composable<ReaderRoute> {
                        ReaderScreen(onBack = safePopBack)
                    }
                    composable<SettingsRoute> {
                        SettingsScreen(onBack = safePopBack)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingPdfIntent(intent)
    }

    private fun handleIncomingPdfIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri: Uri = intent.data ?: return
        lifecycleScope.launch {
            try {
                if ((intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
                    val rwFlags = intent.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    if (rwFlags != 0) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(uri, rwFlags)
                        }.onFailure {
                            if ((rwFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) {
                                runCatching {
                                    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                            }
                        }
                    }
                }
                val existing = libraryRepository.getBookByUri(uri.toString())
                val bookId = if (existing != null) {
                    existing.id
                } else {
                    val info = pdfEngineManager.extractBookInfo(uri)
                    libraryRepository.upsertBook(
                        uri = uri.toString(),
                        title = info.title,
                        author = info.author,
                        pageCount = info.pageCount,
                        coverPath = info.coverPath,
                        fileSizeBytes = info.fileSizeBytes,
                    )
                }
                if (bookId > 0L) {
                    pendingOpenBookId.value = bookId
                } else {
                    Toast.makeText(this@MainActivity, R.string.open_pdf_failed, Toast.LENGTH_LONG).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                Toast.makeText(this@MainActivity, R.string.open_pdf_failed, Toast.LENGTH_LONG).show()
            }
        }
    }
}
