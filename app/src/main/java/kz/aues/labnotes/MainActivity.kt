package kz.aues.labnotes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kz.aues.labnotes.platform.FeatureFlags
import kz.aues.labnotes.platform.Telemetry
import kz.aues.labnotes.platform.UpdateChecker
import kz.aues.labnotes.ui.LabNotesTheme

class MainActivity : ComponentActivity() {
    private lateinit var updateChecker: UpdateChecker
    private var searchEnabled by mutableStateOf(true)
    private var showPrivacyNotice by mutableStateOf(false)
    private var lastNoteHint by mutableStateOf("")

    /** 1.3.0: ағымдағы пайдаланушы. null — кіру/тіркелу экраны көрсетіледі. */
    private var account by mutableStateOf<Account?>(null)

    private val updateLauncher =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode != RESULT_OK) {
                Telemetry.event("in_app_update_declined")
                // IMMEDIATE жаңартудан бас тартса — қосымшаны жабамыз
                finish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val store = AccountStore(this)
        account = store.currentAccount()
        val flags = FeatureFlags(this)
        searchEnabled = flags.searchEnabled
        updateChecker = UpdateChecker(this, updateLauncher)

        flags.fetch {
            searchEnabled = flags.searchEnabled
            if (flags.searchEnabled) {
                // 1.2.0: соңғы жазбаның қысқаша атауы (search_enabled жалауымен басқарылады)
                // 1.2.1 hotfix: бос тізімде first() NoSuchElementException берді → firstOrNull()
                lastNoteHint = account?.let { acc ->
                    UserNoteRepository(this, acc.id).load().firstOrNull()?.title?.take(HINT_LENGTH)
                }.orEmpty()
            }
            updateChecker.checkForcedUpdate(flags.minSupportedVersionCode)
        }
        Telemetry.event("app_open", mapOf("version" to BuildConfig.VERSION_NAME))
        // 1.1.0: API адресі тек debug/staging-те көрсетіледі (релизде ішкі ақпарат көрінбейді)
        val footer =
            buildString {
                append("v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                if (BuildConfig.SHOW_DEBUG_TOOLS) append(" · ${BuildConfig.API_BASE_URL}")
            }

        // 1.1.0: алғашқы іске қосуда құпиялылық туралы хабарлама
        val prefs = getSharedPreferences(PREFS_APP, MODE_PRIVATE)
        showPrivacyNotice = !prefs.getBoolean(KEY_PRIVACY_ACK, false)

        setContent {
            LabNotesTheme {
                val current = account
                if (current == null) {
                    AuthScreen(store = store, footer = footer, onAuthenticated = { signedIn ->
                        // Алғашқы тіркелген пайдаланушыға 1.2.x-тегі ортақ жазбалар көшіріледі.
                        if (store.accountCount() == 1) UserNoteRepository(this, signedIn.id).importLegacyNotes()
                        Telemetry.event("login")
                        account = signedIn
                    })
                } else {
                    HomeScreen(
                        account = current,
                        store = store,
                        searchEnabled = searchEnabled,
                        footer = if (lastNoteHint.isEmpty()) footer else "$footer · Соңғы: $lastNoteHint",
                        onAccountChanged = { account = it },
                        onSignedOut = {
                            lastNoteHint = ""
                            account = null
                        }
                    )
                }
                if (showPrivacyNotice) {
                    PrivacyNoticeDialog(onAccept = {
                        prefs.edit().putBoolean(KEY_PRIVACY_ACK, true).apply()
                        showPrivacyNotice = false
                        Telemetry.event("privacy_notice_accepted")
                    })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateChecker.resumeIfInProgress()
    }

    private companion object {
        const val PREFS_APP = "app"
        const val KEY_PRIVACY_ACK = "privacy_ack"
        const val HINT_LENGTH = 20
    }
}

@Composable
private fun PrivacyNoticeDialog(onAccept: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Құпиялылық") },
        text = {
            Text(
                "Жазбаларыңыз тек осы құрылғыда сақталады. Қосымша тұрақтылықты жақсарту үшін " +
                    "анонимді крэш-есептер мен жалпы статистиканы жібереді. Толығырақ: " +
                    "settrebaj-web.github.io/LabNotes/privacy-policy.html"
            )
        },
        confirmButton = { TextButton(onClick = onAccept) { Text("Түсінікті") } }
    )
}
