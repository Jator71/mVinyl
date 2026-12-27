package com.msuite.mvinyl.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.msuite.mvinyl.AppViewModel
import com.msuite.mvinyl.BuildConfig
import com.msuite.mvinyl.Page
import com.msuite.mvinyl.core.Session

@Composable
fun SignInPage(vm: AppViewModel) {
    var address by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    // Not saved, so that it never gets written anywhere.
    var password by remember { mutableStateOf("") }
    val ready = address.isNotBlank() && name.isNotBlank() && !vm.signingIn
    val go = { if (ready) vm.signIn(address, name, password) }

    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        if (vm.server == null) Text(
            buildAnnotatedString { append("m"); withStyle(SpanStyle(Palette.Gold)) { append("Vinyl") } },
            style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = Palette.White,
        )
        Text("Sign in to mHub, Jellyfin or Emby to play the music on it.", Modifier.widthIn(max = 420.dp), color = Palette.Muted)
        val field = Modifier.widthIn(max = 420.dp).fillMaxWidth()
        val next = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Next)
        OutlinedTextField(address, { address = it }, field, label = { Text("Address") }, supportingText = { Text("With the port, such as 192.168.1.10:8096") }, singleLine = true, keyboardOptions = next.copy(keyboardType = KeyboardType.Uri))
        OutlinedTextField(name, { name = it }, field, label = { Text("User name") }, singleLine = true, keyboardOptions = next)
        OutlinedTextField(
            password, { password = it }, field, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { go() }),
        )
        vm.signInError?.let { Text(it, field, color = MaterialTheme.colorScheme.error) }
        Button({ go() }, field, enabled = ready) {
            if (vm.signingIn) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Text("Sign in")
        }
    }

    vm.unsafe?.let { server ->
        AlertDialog(
            { vm.unsafe = null },
            { Button({ vm.signIn(address, name, password, evenUnsafe = true) }) { Text("Sign in anyway") } },
            dismissButton = { TextButton({ vm.unsafe = null }) { Text("Cancel") } },
            title = { Text("This connection isn't encrypted") },
            text = { Text("${server.name} was only found at ${server.url}. Your password would go over the internet in a form that others on the way can read.") },
        )
    }
}

@Composable
fun SettingsPage(vm: AppViewModel) = Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(8.dp)) {
    var leaving by remember { mutableStateOf<Session?>(null) }
    Text("Servers", color = Palette.Cyan, style = MaterialTheme.typography.labelLarge)
    for (session in vm.sessions) {
        val used = session.id == vm.server?.session?.id
        Row(Modifier.fillMaxWidth().clickable(enabled = !used) { vm.use(session) }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(used, { if (!used) vm.use(session) })
            Column(Modifier.weight(1f)) {
                Text(session.name)
                Text("${session.kind.label} · ${session.userName} · ${session.url.substringAfter("://")}", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            }
            TextButton({ leaving = session }) { Text("Sign out") }
        }
    }
    OutlinedButton({ vm.signInError = null; vm.open(Page.AddServer) }) { Text("Add a server") }
    Text("Playing", Modifier.padding(top = 24.dp), color = Palette.Cyan, style = MaterialTheme.typography.labelLarge)
    SwitchRow("Show a 45 in place of the album art", "A turning record with the song, artist and album on its label.", vm.showSingle, vm::turnSingle)
    val crackle by vm.crackle.collectAsStateWithLifecycle()
    SwitchRow("Sound of a record", "Soft crackles and pops under the music. Your files aren't changed.", crackle, vm::turnCrackle)
    Text("mVinyl ${BuildConfig.VERSION_NAME}", Modifier.padding(top = 24.dp), color = Palette.Muted, style = MaterialTheme.typography.bodySmall)

    leaving?.let { session ->
        AlertDialog(
            { leaving = null },
            { Button({ leaving = null; vm.signOut(session) }) { Text("Sign out") } },
            dismissButton = { TextButton({ leaving = null }) { Text("Cancel") } },
            title = { Text("Sign out of ${session.name}?") },
            text = { Text("Your music and playlists stay on the server.") },
        )
    }
}

@Composable
private fun SwitchRow(name: String, detail: String, on: Boolean, turn: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = turn).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 16.dp)) {
        Text(name)
        Text(detail, color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
    }
    Switch(on, null)
}
