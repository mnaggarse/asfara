package com.mnaggarse.kotoby

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.mnaggarse.kotoby.feature.library.LibraryScreen
import com.mnaggarse.kotoby.feature.reader.ReaderScreen
import com.mnaggarse.kotoby.feature.settings.SettingsScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import javax.inject.Inject

@Serializable
data object LibraryRoute

@Serializable
data class ReaderRoute(val bookId: Long)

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
        handleIncomingPdfIntent(intent)

        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val openBookId by pendingOpenBookId.collectAsStateWithLifecycle()

            KotobyTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColor,
                palettePreset = settings.palettePreset,
            ) {
                val navController = rememberNavController()

                LaunchedEffect(openBookId) {
                    val id = openBookId ?: return@LaunchedEffect
                    pendingOpenBookId.value = null
                    navController.navigate(ReaderRoute(id))
                }

                NavHost(
                    navController = navController,
                    startDestination = LibraryRoute,
                ) {
                    composable<LibraryRoute> {
                        LibraryScreen(
                            onOpenBook = { bookId -> navController.navigate(ReaderRoute(bookId)) },
                            onOpenSettings = { navController.navigate(SettingsRoute) },
                        )
                    }
                    composable<ReaderRoute> {
                        ReaderScreen(onBack = { navController.popBackStack() })
                    }
                    composable<SettingsRoute> {
                        SettingsScreen(onBack = { navController.popBackStack() })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingPdfIntent(intent)
    }

    private fun handleIncomingPdfIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri: Uri = intent.data ?: return
        lifecycleScope.launch {
            runCatching {
                val flags = intent.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                if (flags != 0) contentResolver.takePersistableUriPermission(uri, flags)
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
            pendingOpenBookId.value = bookId
        }
    }
}
