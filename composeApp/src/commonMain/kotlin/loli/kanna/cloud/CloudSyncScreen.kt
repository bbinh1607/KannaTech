package loli.kanna.cloud

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import com.example.shared.cloud.CloudError
import com.example.shared.cloud.CloudPhase
import com.example.shared.cloud.CloudStatus
import com.example.shared.cloud.CloudSyncService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import loli.kanna.resources.*
import org.jetbrains.compose.resources.StringResource
import loli.kanna.localization.appStringResource as stringResource
import loli.kanna.ui.motion.LocalMotionEnabled
import org.koin.compose.koinInject

/** Optional cloud backup destination; local use never requires authentication. */
class CloudSyncScreen : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val service = koinInject<CloudSyncService>()
        val status by service.state.collectAsState()
        val scope = rememberCoroutineScope()
        val navigator = LocalNavigator.current
        var endpoint by remember(service) { mutableStateOf(service.endpoint) }
        var email by remember { mutableStateOf("") }
        // Credentials live only in this composition, never in saved state.
        var password by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var register by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var localError by remember { mutableStateOf<CloudError?>(null) }
        var resolution by remember { mutableStateOf<Boolean?>(null) }
        val working = busy || status.phase == CloudPhase.SYNCING
        val connected = status.email != null
        fun runAction(action: suspend () -> Unit) {
            if (working) return
            busy = true
            localError = null
            scope.launch {
                try {
                    action()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    localError = service.state.value.error ?: CloudError.SERVER
                } finally {
                    busy = false
                }
            }
        }
        Scaffold(topBar = {
            TopAppBar(title = { Text(stringResource(Res.string.cloud_title)) }, navigationIcon = {
                IconButton(onClick = { navigator?.pop() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.cloud_back))
                }
            })
        }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
                    .wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 600.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CloudSync, contentDescription = null)
                        SyncPhaseLabel(status)
                        Text(stringResource(Res.string.cloud_optional), style = MaterialTheme.typography.bodyMedium)
                        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
                (localError ?: status.error)?.let {
                    Text(stringResource(errorText(it)), color = MaterialTheme.colorScheme.error)
                }
                if (!connected || status.phase == CloudPhase.AUTH_REQUIRED) {
                    OutlinedTextField(endpoint, { endpoint = it; localError = null },
                        label = { Text(stringResource(Res.string.cloud_endpoint)) },
                        supportingText = { Text(stringResource(Res.string.cloud_endpoint_hint)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        enabled = !working, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium)
                    OutlinedTextField(email, { email = it },
                        label = { Text(stringResource(Res.string.cloud_email)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        enabled = !working, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium)
                    OutlinedTextField(password, { password = it },
                        label = { Text(stringResource(Res.string.cloud_password)) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        enabled = !working, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium)
                    if (register) OutlinedTextField(name, { name = it },
                        label = { Text(stringResource(Res.string.cloud_name)) },
                        enabled = !working, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium)
                    Button(onClick = {
                        runAction {
                            service.connect(endpoint.trim(), email.trim(), password,
                                if (register) name.trim() else null)
                            password = ""
                        }
                    }, enabled = !working && endpoint.isNotBlank() && email.isNotBlank() &&
                        password.isNotBlank() && (!register || name.isNotBlank())) {
                        Text(stringResource(if (register) Res.string.cloud_register else Res.string.cloud_login))
                    }
                    TextButton(onClick = { register = !register; localError = null }, enabled = !working) {
                        Text(stringResource(if (register) Res.string.cloud_switch_login else Res.string.cloud_switch_register))
                    }
                }
                if (connected) {
                    Text(status.email.orEmpty(), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(Res.string.cloud_server, service.endpoint))
                    Text(stringResource(Res.string.cloud_counts, status.pending, status.conflicts))
                    Text(stringResource(Res.string.cloud_binding))
                    Button(onClick = { runAction {
                        if (!service.sync()) localError = service.state.value.error ?: CloudError.SERVER
                    } }, enabled = !working && status.phase != CloudPhase.AUTH_REQUIRED && status.conflicts == 0) {
                        Text(stringResource(Res.string.cloud_sync))
                    }
                    if (status.conflicts > 0 || status.phase == CloudPhase.CONFLICT) {
                        Text(stringResource(Res.string.cloud_conflict_explanation))
                        OutlinedButton(onClick = { resolution = true }, enabled = !working) {
                            Text(stringResource(Res.string.cloud_keep_local))
                        }
                        OutlinedButton(onClick = { resolution = false }, enabled = !working) {
                            Text(stringResource(Res.string.cloud_keep_remote))
                        }
                    }
                    Text(stringResource(Res.string.cloud_logout_hint))
                    TextButton(onClick = { runAction { service.signOut(); password = "" } }, enabled = !working) {
                        Text(stringResource(Res.string.cloud_logout))
                    }
                }
                TextButton(onClick = { navigator?.pop() }) { Text(stringResource(Res.string.cloud_continue_offline)) }
            }
        }
        resolution?.let { preferLocal ->
            AlertDialog(
                onDismissRequest = { resolution = null },
                title = { Text(stringResource(if (preferLocal) Res.string.cloud_keep_local else Res.string.cloud_keep_remote)) },
                text = { Text(stringResource(if (preferLocal) Res.string.cloud_confirm_local else Res.string.cloud_confirm_remote)) },
                confirmButton = { TextButton(onClick = {
                    resolution = null
                    runAction { service.resolveAllConflicts(preferLocal) }
                }, enabled = !working) { Text(stringResource(Res.string.cloud_confirm)) } },
                dismissButton = { TextButton(onClick = { resolution = null }) { Text(stringResource(Res.string.cloud_cancel)) } },
            )
        }
    }
}

/** Compact Home entry point. Navigation remains the caller's responsibility. */
@Composable
fun CloudSyncStatus(onClick: () -> Unit) {
    val service = koinInject<CloudSyncService>()
    val status by service.state.collectAsState()
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        ListItem(
            leadingContent = { Icon(Icons.Default.CloudSync, contentDescription = null) },
            headlineContent = { Text(stringResource(Res.string.cloud_title)) },
            supportingContent = { SyncPhaseLabel(status) },
        )
    }
}

@Composable
private fun SyncPhaseLabel(status: CloudStatus) {
    val message = when {
        status.phase == CloudPhase.READY && status.pending > 0 -> Res.string.cloud_phase_queued
        status.phase == CloudPhase.READY && status.lastSyncMillis != null -> Res.string.cloud_phase_synced
        else -> phaseText(status.phase)
    }
    if (LocalMotionEnabled.current) {
        AnimatedContent(
            targetState = message,
            transitionSpec = { (fadeIn(tween(180)) togetherWith fadeOut(tween(90))).using(null) },
            label = "syncStatus",
        ) { Text(stringResource(it)) }
    } else {
        Text(stringResource(message))
    }
}

private fun phaseText(phase: CloudPhase): StringResource = when (phase) {
    CloudPhase.LOCAL_ONLY -> Res.string.cloud_phase_local
    CloudPhase.READY -> Res.string.cloud_phase_ready
    CloudPhase.SYNCING -> Res.string.cloud_phase_syncing
    CloudPhase.OFFLINE -> Res.string.cloud_phase_offline
    CloudPhase.AUTH_REQUIRED -> Res.string.cloud_phase_auth
    CloudPhase.ERROR -> Res.string.cloud_phase_error
    CloudPhase.CONFLICT -> Res.string.cloud_phase_conflict
}

private fun errorText(error: CloudError): StringResource = when (error) {
    CloudError.AUTH -> Res.string.cloud_error_auth
    CloudError.ENDPOINT -> Res.string.cloud_error_endpoint
    CloudError.NETWORK -> Res.string.cloud_error_network
    CloudError.ACCOUNT_BOUND -> Res.string.cloud_error_bound
    CloudError.SERVER -> Res.string.cloud_error_server
    CloudError.VALIDATION -> Res.string.cloud_error_validation
}
