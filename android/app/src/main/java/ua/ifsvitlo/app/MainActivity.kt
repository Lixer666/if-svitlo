package ua.ifsvitlo.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.launch
import ua.ifsvitlo.app.data.QueueSchedule
import ua.ifsvitlo.app.data.ScheduleRepository
import ua.ifsvitlo.app.data.WidgetDisplayMode
import ua.ifsvitlo.app.ui.MainScreen
import ua.ifsvitlo.app.widget.SvitloWidget
import ua.ifsvitlo.app.widget.SvitloWidgetReceiver
import ua.ifsvitlo.app.worker.ScheduleSyncWorker

class MainActivity : ComponentActivity() {
    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        ScheduleSyncWorker.enqueue(applicationContext)
        SvitloWidgetReceiver.scheduleTick(applicationContext)
        val repo = ScheduleRepository(applicationContext)

        setContent {
            val colorScheme = darkColorScheme(
                primary = Color(0xFF38BDF8),
                secondary = Color(0xFF94A3B8),
                background = Color(0xFF0F1115),
                surface = Color(0xFF171A21),
                surfaceVariant = Color(0xFF1E232D),
                outline = Color(0xFF2C3340),
                onBackground = Color(0xFFF8FAFC),
                onSurface = Color(0xFFF8FAFC),
                onSurfaceVariant = Color(0xFF94A3B8)
            )
            MaterialTheme(colorScheme = colorScheme) {
                val scope = rememberCoroutineScope()
                var selectedQueue by remember { mutableStateOf(repo.getSelectedQueue()) }
                var widgetMode by remember { mutableStateOf(repo.getWidgetMode()) }
                var schedule by remember { mutableStateOf<QueueSchedule?>(repo.loadCache(selectedQueue)) }
                var isLoading by remember { mutableStateOf(false) }
                var errorMessage by remember { mutableStateOf<String?>(null) }

                fun refresh(queue: String) {
                    scope.launch {
                        isLoading = true
                        errorMessage = null
                        val result = repo.fetchSchedule(queue)
                        result.onSuccess {
                            schedule = it
                            SvitloWidget().updateAll(applicationContext)
                        }.onFailure {
                            errorMessage = it.localizedMessage ?: "Невідома помилка"
                        }
                        isLoading = false
                    }
                }

                LaunchedEffect(selectedQueue) {
                    refresh(selectedQueue)
                }

                MainScreen(
                    selectedQueue = selectedQueue,
                    widgetMode = widgetMode,
                    schedule = schedule,
                    isLoading = isLoading,
                    errorMessage = errorMessage,
                    onSelectQueue = { newQueue ->
                        repo.setSelectedQueue(newQueue)
                        selectedQueue = newQueue
                    },
                    onSelectWidgetMode = { newMode ->
                        repo.setWidgetMode(newMode)
                        widgetMode = newMode
                        scope.launch { SvitloWidget().updateAll(applicationContext) }
                    },
                    onRefresh = { refresh(selectedQueue) }
                )
            }
        }
    }
}
