@file:Suppress("TooManyFunctions")

package kz.aues.labnotes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kz.aues.labnotes.platform.Telemetry

/** Кіргеннен кейінгі негізгі қабық: «Жазбалар» және «Профиль» қойындылары. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    account: Account,
    store: AccountStore,
    searchEnabled: Boolean,
    footer: String,
    onAccountChanged: (Account) -> Unit,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val repository = remember(account.id) { UserNoteRepository(context, account.id) }
    var notes by remember(account.id) { mutableStateOf(repository.load()) }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // Редактор: editorOpen — экран ашық, editingId — null болса жаңа жазба.
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun toast(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    if (editorOpen) {
        val existing = notes.firstOrNull { it.id == editingId }
        NoteEditorScreen(
            note = existing,
            onClose = { editorOpen = false },
            onSave = { title, body ->
                when (val r = repository.save(existing?.id, title, body)) {
                    is SaveResult.Saved -> {
                        notes = r.notes
                        editorOpen = false
                        Telemetry.event(if (existing == null) "note_added" else "note_edited")
                        toast(if (existing == null) "Жазба қосылды" else "Жазба сақталды")
                        null
                    }
                    is SaveResult.Invalid -> r.message
                }
            },
            onDelete = {
                if (existing != null) {
                    notes = repository.delete(existing.id)
                    Telemetry.event("note_deleted")
                    toast("Жазба жойылды")
                }
                editorOpen = false
            }
        )
        return
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(if (tab == 0) "Менің жазбаларым" else "Профиль") }) },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (tab == 0) {
                ExtendedFloatingActionButton(
                    onClick = {
                        editingId = null
                        editorOpen = true
                    },
                    icon = { Text("＋", fontSize = 20.sp) },
                    text = { Text("Жаңа жазба") }
                )
            }
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Text("📝", fontSize = 20.sp) },
                    label = { Text("Жазбалар") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Text("👤", fontSize = 20.sp) },
                    label = { Text("Профиль") }
                )
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (tab == 0) {
                NotesTab(
                    notes = notes,
                    searchEnabled = searchEnabled,
                    footer = footer,
                    onOpen = { note ->
                        editingId = note.id
                        editorOpen = true
                    }
                )
            } else {
                ProfileTab(
                    account = account,
                    noteCount = notes.size,
                    store = store,
                    onAccountChanged = onAccountChanged,
                    onDeleted = {
                        repository.deleteAll()
                        onSignedOut()
                    },
                    onSignedOut = onSignedOut,
                    toast = ::toast
                )
            }
        }
    }
}

@Composable
private fun NotesTab(notes: List<UserNote>, searchEnabled: Boolean, footer: String, onOpen: (UserNote) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val visible = if (searchEnabled) UserNoteRules.search(notes, query) else notes

    Column(Modifier.padding(horizontal = 16.dp).fillMaxSize()) {
        if (searchEnabled) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Іздеу (тақырып немесе мазмұн)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Text(
            "Барлығы: ${notes.size}" + if (query.isNotBlank()) " · табылды: ${visible.size}" else "",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(vertical = 6.dp)
        )
        if (notes.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "Әзірге жазба жоқ.\n«Жаңа жазба» батырмасын басыңыз.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                items(visible, key = { it.id }) { note -> NoteCard(note, onClick = { onOpen(note) }) }
            }
        }
        Text(footer, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(vertical = 8.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteCard(note: UserNote, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(
                note.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (note.body.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    UserNoteRules.preview(note.body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(formatDate(note), style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun formatDate(note: UserNote): String {
    val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    val created = fmt.format(Date(note.createdAt))
    return if (note.updatedAt > note.createdAt) "$created · өзгертілді ${fmt.format(Date(note.updatedAt))}" else created
}

/** Жазбаны жасау/өңдеу экраны: тақырып пен мазмұн бөлек өрістерде. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteEditorScreen(note: UserNote?, onClose: () -> Unit, onSave: (title: String, body: String) -> String?, onDelete: () -> Unit) {
    var title by rememberSaveable { mutableStateOf(note?.title.orEmpty()) }
    var body by rememberSaveable { mutableStateOf(note?.body.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val changed = title != note?.title.orEmpty() || body != note?.body.orEmpty()
    fun tryClose() {
        if (changed) confirmDiscard = true else onClose()
    }
    BackHandler { tryClose() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { TextButton(onClick = { tryClose() }) { Text("← Артқа") } },
                title = { Text(if (note == null) "Жаңа жазба" else "Жазба") },
                actions = {
                    if (note != null) {
                        TextButton(onClick = { confirmDelete = true }) {
                            Text("Жою", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = { error = onSave(title, body) }) { Text("Сақтау") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it.take(UserNoteRules.MAX_TITLE)
                    error = null
                },
                label = { Text("Тақырыбы") },
                placeholder = { Text("Мысалы: Мобильді қосымшалар — 9-дәріс") },
                singleLine = true,
                isError = error != null,
                supportingText = {
                    Text(error ?: "${title.length} / ${UserNoteRules.MAX_TITLE}")
                },
                textStyle = MaterialTheme.typography.titleMedium,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = body,
                onValueChange = { body = it.take(UserNoteRules.MAX_BODY) },
                label = { Text("Мазмұны") },
                placeholder = { Text("Жазбаның толық мәтінін осында жазыңыз…") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
            if (note != null) {
                Text(formatDate(note), style = MaterialTheme.typography.labelSmall)
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Жазбаны жою керек пе?",
            text = "«${note?.title.orEmpty().take(PREVIEW)}» біржола жойылады.",
            confirm = "Жою",
            onDismiss = { confirmDelete = false },
            onConfirm = onDelete
        )
    }
    if (confirmDiscard) {
        ConfirmDialog(
            title = "Өзгерістерді сақтамай шығу керек пе?",
            text = "Сақталмаған мәтін жоғалады.",
            confirm = "Шығу",
            onDismiss = { confirmDiscard = false },
            onConfirm = onClose
        )
    }
}

@Composable
private fun ProfileTab(
    account: Account,
    noteCount: Int,
    store: AccountStore,
    onAccountChanged: (Account) -> Unit,
    onDeleted: () -> Unit,
    onSignedOut: () -> Unit,
    toast: (String) -> Unit
) {
    var dialog by rememberSaveable { mutableStateOf(ProfileDialog.NONE) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(96.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    AuthRules.initials(account.name),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Text(account.name, style = MaterialTheme.typography.headlineSmall)
        Text(account.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoRow("Жазбалар саны", noteCount.toString())
                HorizontalDivider()
                InfoRow("Тіркелген күні", DateFormat.getDateInstance().format(Date(account.createdAt)))
                HorizontalDivider()
                InfoRow("Деректер", "Тек осы құрылғыда")
            }
        }
        OutlinedButton(onClick = { dialog = ProfileDialog.RENAME }, modifier = Modifier.fillMaxWidth()) { Text("Атын өзгерту") }
        OutlinedButton(onClick = { dialog = ProfileDialog.PASSWORD }, modifier = Modifier.fillMaxWidth()) {
            Text("Құпиясөзді өзгерту")
        }
        Button(onClick = { dialog = ProfileDialog.LOGOUT }, modifier = Modifier.fillMaxWidth()) { Text("Шығу") }
        TextButton(onClick = { dialog = ProfileDialog.DELETE }) {
            Text("Аккаунтты жою", color = MaterialTheme.colorScheme.error)
        }
    }

    when (dialog) {
        ProfileDialog.NONE -> Unit
        ProfileDialog.RENAME ->
            TextInputDialog(
                title = "Атын өзгерту",
                initial = account.name,
                label = "Аты-жөні",
                confirm = "Сақтау",
                onDismiss = { dialog = ProfileDialog.NONE },
                onConfirm = { newName ->
                    when (val r = store.rename(account.id, newName)) {
                        is AuthResult.Success -> {
                            onAccountChanged(r.account)
                            dialog = ProfileDialog.NONE
                            toast("Аты сақталды")
                            null
                        }
                        is AuthResult.Failure -> r.message
                    }
                }
            )
        ProfileDialog.PASSWORD ->
            ChangePasswordDialog(
                onDismiss = { dialog = ProfileDialog.NONE },
                onConfirm = { old, new, done ->
                    scope.launch {
                        val r = withContext(Dispatchers.Default) { store.changePassword(account.id, old, new) }
                        if (r is AuthResult.Success) {
                            dialog = ProfileDialog.NONE
                            toast("Құпиясөз өзгертілді")
                            Telemetry.event("password_changed")
                        }
                        done((r as? AuthResult.Failure)?.message)
                    }
                }
            )
        ProfileDialog.LOGOUT ->
            ConfirmDialog(
                title = "Шығу керек пе?",
                text = "Жазбаларыңыз сақталады. Қайта кіру үшін email мен құпиясөз керек.",
                confirm = "Шығу",
                onDismiss = { dialog = ProfileDialog.NONE },
                onConfirm = {
                    store.logout()
                    Telemetry.event("logout")
                    onSignedOut()
                }
            )
        ProfileDialog.DELETE ->
            DeleteAccountDialog(
                onDismiss = { dialog = ProfileDialog.NONE },
                onConfirm = { password, done ->
                    scope.launch {
                        val r = withContext(Dispatchers.Default) { store.delete(account.id, password) }
                        if (r is AuthResult.Success) {
                            Telemetry.event("account_deleted")
                            onDeleted()
                        } else {
                            done((r as AuthResult.Failure).message)
                        }
                    }
                }
            )
    }
}

private enum class ProfileDialog { NONE, RENAME, PASSWORD, LOGOUT, DELETE }

private const val PREVIEW = 40

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontWeight = FontWeight.Medium)
    }
}

/** onConfirm қате мәтінін қайтарады, null — сәтті. */
@Composable
private fun TextInputDialog(
    title: String,
    initial: String,
    label: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> String?
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    error = null
                },
                label = { Text(label) },
                isError = error != null,
                supportingText = { error?.let { Text(it) } }
            )
        },
        confirmButton = { TextButton(onClick = { error = onConfirm(text) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Болдырмау") } }
    )
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Болдырмау") } }
    )
}

@Composable
private fun ChangePasswordDialog(onDismiss: () -> Unit, onConfirm: (old: String, new: String, done: (String?) -> Unit) -> Unit) {
    var old by remember { mutableStateOf("") }
    var new by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Құпиясөзді өзгерту") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PasswordField(old, { old = it }, "Қазіргі құпиясөз", visible, { visible = !visible })
                PasswordField(new, { new = it }, "Жаңа құпиясөз", visible, { visible = !visible })
                PasswordField(repeat, { repeat = it }, "Жаңасын қайталаңыз", visible, { visible = !visible })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                error = AuthRules.confirmError(new, repeat)
                if (error == null) {
                    busy = true
                    onConfirm(old, new) {
                        busy = false
                        error = it
                    }
                }
            }) { Text("Сақтау") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Болдырмау") } }
    )
}

@Composable
private fun DeleteAccountDialog(onDismiss: () -> Unit, onConfirm: (password: String, done: (String?) -> Unit) -> Unit) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Аккаунтты жою") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Аккаунт пен оның барлық жазбалары біржола жойылады. Растау үшін құпиясөзді енгізіңіз.")
                PasswordField(password, { password = it }, "Құпиясөз", visible, { visible = !visible })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && password.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                onClick = {
                    busy = true
                    onConfirm(password) {
                        busy = false
                        error = it
                    }
                }
            ) { Text("Жою") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Болдырмау") } }
    )
}
