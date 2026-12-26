@file:OptIn(ExperimentalLayoutApi::class)

package com.lihan.localvault.feature.vault.presentation.create

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lihan.localvault.R
import com.lihan.localvault.core.domain.FieldType
import com.lihan.localvault.core.domain.session.SessionManager
import com.lihan.localvault.core.presentation.ui.theme.LocalVaultIcons
import com.lihan.localvault.core.presentation.ui.theme.LocalVaultTheme
import com.lihan.localvault.core.presentation.util.ObserveAsEvents
import com.lihan.localvault.core.presentation.util.biometric.BiometricAvailability
import com.lihan.localvault.core.presentation.util.biometric.BiometricPromptManager
import com.lihan.localvault.core.presentation.util.biometric.BiometricResult
import com.lihan.localvault.feature.vault.presentation.create.components.AddEntryBottomSheet
import com.lihan.localvault.feature.vault.presentation.create.components.AttachmentSection
import com.lihan.localvault.feature.vault.presentation.create.components.CreateVaultFieldItem
import com.lihan.localvault.feature.vault.presentation.create.components.CreateVaultTopAppBar
import com.lihan.localvault.feature.vault.presentation.create.components.IconPickerBottomSheet
import com.lihan.localvault.feature.vault.presentation.create.components.VaultColorPickerRow
import com.lihan.localvault.feature.vault.presentation.create.components.VaultTitleInputSection
import com.lihan.localvault.feature.vault.presentation.model.VaultFieldUi
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import java.io.File

@Composable
fun CreateVaultRoot(
    vaultId: Long? = null,
    viewModel: CreateVaultViewModel = koinViewModel(),
    sessionManager: SessionManager = koinInject(),
    biometricPromptManager: BiometricPromptManager = koinInject(),
    onBack: () -> Unit = {}
) {
    LaunchedEffect(vaultId) {
        viewModel.onAction(CreateVaultAction.OnInit(vaultId))
    }

    val state by viewModel.state.collectAsStateWithLifecycle()
    val isSessionUnlocked by sessionManager.isSessionUnlocked.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val currentActivity = LocalActivity.current as? FragmentActivity
    val isBiometricAvailable = remember(biometricPromptManager) {
        biometricPromptManager.checkBiometricAvailability() == BiometricAvailability.READY
    }
    var wasBackgrounded by remember { mutableStateOf(false) }

    val isLocked = isBiometricAvailable && !isSessionUnlocked && (vaultId != null || wasBackgrounded)

    val requestBiometricUnlock: () -> Unit = {
        val activity = currentActivity ?: (context as? FragmentActivity)
        if (activity == null) {
            Toast.makeText(
                context,
                context.getString(R.string.error_activity_not_found),
                Toast.LENGTH_SHORT
            ).show()
        } else {
            biometricPromptManager.promptBiometric(
                activity = activity,
                title = context.getString(R.string.biometric_prompt_title),
                subtitle = context.getString(R.string.biometric_prompt_subtitle)
            ) { result ->
                if (result is BiometricResult.Success) {
                    sessionManager.unlock()
                }
            }
        }
    }

    LaunchedEffect(isLocked) {
        if (isLocked) {
            requestBiometricUnlock()
        }
    }

    DisposableEffect(currentActivity) {
        val activity = currentActivity ?: return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    wasBackgrounded = true
                }
                Lifecycle.Event.ON_START -> {
                    sessionManager.onAppForeground()
                }
                else -> Unit
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose {
            activity.lifecycle.removeObserver(observer)
        }
    }

    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    var pendingCameraPhoto by remember { mutableStateOf<Pair<Uri, File>?>(null) }

    val takePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val pending = pendingCameraPhoto
        if (pending != null) {
            if (success) {
                viewModel.onAction(CreateVaultAction.OnFileSelected(pending.first, pending.second))
            } else {
                viewModel.onAction(CreateVaultAction.OnCameraCancelled(pending.second))
            }
        }
        pendingCameraPhoto = null
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        uri?.let {
            viewModel.onAction(CreateVaultAction.OnFileSelected(it))
        }
    }

    val pickDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            viewModel.onAction(CreateVaultAction.OnFileSelected(it))
        }
    }

    ObserveAsEvents(viewModel.events) { event ->
        when (event) {
            is CreateVaultEvent.SaveSuccess -> onBack()
            is CreateVaultEvent.LaunchCamera -> {
                event.uri?.let {
                    pendingCameraPhoto = Pair(it, event.tempFile)
                    takePhotoLauncher.launch(it)
                }
            }
            is CreateVaultEvent.LaunchPhotoPicker -> {
                pickPhotoLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            }
            is CreateVaultEvent.LaunchDocumentPicker -> {
                pickDocumentLauncher.launch(
                    arrayOf(
                        "application/pdf",
                        "text/*",
                        "application/msword",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/octet-stream"
                    )
                )
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        CreateVaultScreen(
            state = state,
            modifier = if (isLocked) Modifier.blur(24.dp) else Modifier,
            onAction = { action ->
                when (action) {
                    is CreateVaultAction.OnBackClick -> onBack()
                    is CreateVaultAction.OnPasteTitle -> {
                        clipboardManager.getText()?.text?.let { clipText ->
                            state.vaultTitle.edit {
                                replace(0, length, clipText)
                            }
                        }
                    }
                    is CreateVaultAction.OnPasteField -> {
                        clipboardManager.getText()?.text?.let { clipText ->
                            state.fields.find { it.id == action.fieldId }?.state?.edit {
                                replace(0, length, clipText)
                            }
                        }
                    }
                    else -> viewModel.onAction(action)
                }
            }
        )

        AnimatedVisibility(
            visible = isLocked,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.88f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = requestBiometricUnlock
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .background(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                shape = CircleShape
                            )
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LocalVaultIcons.Fingerprint,
                            contentDescription = stringResource(R.string.biometric_prompt_title),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(40.dp)
                        )
                    }

                    Text(
                        text = stringResource(R.string.vault_locked),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    )

                    Text(
                        text = stringResource(R.string.biometric_prompt_subtitle),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.outline,
                            textAlign = TextAlign.Center
                        )
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = requestBiometricUnlock,
                        shape = RoundedCornerShape(24.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = LocalVaultIcons.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.tap_to_unlock),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateVaultScreen(
    state: CreateVaultState,
    onAction: (CreateVaultAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val cardBackgroundColor = state.color
        .copy(alpha = 0.14f)
        .compositeOver(MaterialTheme.colorScheme.surfaceContainer)

    val focusManager = LocalFocusManager.current
    val isImeVisible = WindowInsets.isImeVisible
    val lazyListState = rememberLazyListState()

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .clickable(
            onClick = {
                focusManager.clearFocus(true)
            }
        ),
        topBar = {
            CreateVaultTopAppBar(
                isEditing = state.vaultId != null,
                isLoading = state.isLoading,
                color = state.color,
                onBackClick = { onAction(CreateVaultAction.OnBackClick) },
                onAddClick = {
                    focusManager.clearFocus(true)
                    onAction(CreateVaultAction.OnOpenAddMenu)
                },
                onSaveClick = { onAction(CreateVaultAction.OnSaveClick) }
            )
        },
        containerColor = cardBackgroundColor
    ) { paddingValues ->

        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(vertical = 8.dp)
        ) {
            item(key = "color_picker") {
                VaultColorPickerRow(
                    selectedColor = state.color,
                    onColorSelect = { color ->
                        onAction(CreateVaultAction.OnSelectColor(color))
                    }
                )
            }

            item(key = "title_section") {
                VaultTitleInputSection(
                    titleState = state.vaultTitle,
                    iconResId = state.iconResId,
                    color = state.color,
                    onIconClick = { onAction(CreateVaultAction.OnOpenIconPicker) },
                    onPasteClick = { onAction(CreateVaultAction.OnPasteTitle) }
                )
            }

            itemsIndexed(
                items = state.fields,
                key = { _, field -> field.id }
            ) { index, field ->
                CreateVaultFieldItem(
                    field = field,
                    onTogglePasswordVisibility = {
                        onAction(CreateVaultAction.OnTogglePasswordVisibility(field.id))
                    },
                    onPasteField = {
                        onAction(CreateVaultAction.OnPasteField(field.id))
                    },
                    onRemoveField = {
                        onAction(CreateVaultAction.OnRemoveField(field.id))
                    },
                    onMoveUp = if (index > 0) {
                        { onAction(CreateVaultAction.OnMoveField(index, index - 1)) }
                    } else null,
                    modifier = Modifier.animateItem()
                )
            }

            item(key = "attachment_section") {
                AttachmentSection(
                    attachments = state.attachments,
                    isProcessing = state.isProcessingAttachment,
                    onRemoveAttachment = { id ->
                        onAction(CreateVaultAction.OnRemoveAttachment(id))
                    }
                )
            }

            item(key = "bottom_spacer") {
                Spacer(Modifier.height(if (isImeVisible) 48.dp else 16.dp))
            }
        }
    }

    if (state.isAddMenuOpen) {
        val singleLineAccount = stringResource(R.string.account)
        val singleLineOtherInput = stringResource(R.string.single_line_input)
        val password = stringResource(R.string.password)
        val multiLine = stringResource(R.string.note)

        AddEntryBottomSheet(
            onDismiss = { onAction(CreateVaultAction.OnDismissAddMenu) },
            onAddField = { fieldType ->
                val label = when (fieldType) {
                    FieldType.SINGLE_LINE -> if (state.fields.none { it.type == FieldType.SINGLE_LINE }) {
                        singleLineAccount
                    } else {
                        singleLineOtherInput
                    }
                    FieldType.PASSWORD -> password
                    FieldType.MULTI_LINE -> multiLine
                }
                onAction(CreateVaultAction.OnAddField(fieldType, label))
            },
            onAction = onAction
        )
    }

    if (state.isIconPickerOpen) {
        IconPickerBottomSheet(
            selectedIconIndex = state.iconIndex,
            color = state.color,
            onSelectIcon = { index ->
                onAction(CreateVaultAction.OnSelectIcon(index))
            },
            onDismiss = { onAction(CreateVaultAction.OnDismissIconPicker) }
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CreateVaultScreenPreview() {
    LocalVaultTheme {
        CreateVaultScreen(
            state = CreateVaultState(
                fields = listOf(
                    VaultFieldUi(type = FieldType.SINGLE_LINE, label = "帳號"),
                    VaultFieldUi(type = FieldType.PASSWORD, label = "密碼")
                ),
                isAddMenuOpen = true
            ),
            onAction = {}
        )
    }
}
